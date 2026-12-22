package pt.ua.tqs.barkito.reporting.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.maintenance.application.SlaService;
import pt.ua.tqs.barkito.maintenance.application.TicketService;
import pt.ua.tqs.barkito.maintenance.models.Ticket;
import pt.ua.tqs.barkito.maintenance.models.TicketType;
import pt.ua.tqs.barkito.reporting.models.KpiPeriod;
import pt.ua.tqs.barkito.reporting.models.KpiSummary;
import pt.ua.tqs.barkito.reporting.models.ServiceKpis;
import pt.ua.tqs.barkito.reporting.models.TripsOnDay;
import pt.ua.tqs.barkito.rules.application.RulesService;
import pt.ua.tqs.barkito.rules.models.OperatingHours;
import pt.ua.tqs.barkito.trips.application.TripService;
import pt.ua.tqs.barkito.trips.models.Trip;

/**
 * US-31: the business KPIs of a period, computed from the trips and the tickets. The fleet and the
 * operating hours are the current ones, since their history is not kept. A period that includes
 * today counts until now.
 */
@Service
public class KpiService {

  /** The states of a boat that is not in service. */
  private static final Set<BoatState> OUT_OF_SERVICE =
      EnumSet.of(BoatState.INACTIVE, BoatState.RETIRED);

  private static final double SECONDS_PER_HOUR = Duration.ofHours(1).toSeconds();

  private final TripService trips;
  private final TicketService tickets;
  private final BoatService boats;
  private final RulesService rules;
  private final SlaService slaDeadlines;
  private final Clock clock;

  public KpiService(
      TripService trips,
      TicketService tickets,
      BoatService boats,
      RulesService rules,
      SlaService slaDeadlines,
      Clock clock) {
    this.trips = trips;
    this.tickets = tickets;
    this.boats = boats;
    this.rules = rules;
    this.slaDeadlines = slaDeadlines;
    this.clock = clock;
  }

  /**
   * The KPIs from the day {@code from} to the day {@code to}, both included.
   *
   * @throws pt.ua.tqs.barkito.reporting.models.InvalidKpiPeriodException when the period is outside
   *     its limits
   */
  @Transactional(readOnly = true)
  public ServiceKpis kpis(LocalDate from, LocalDate to) {
    Instant now = clock.instant();
    KpiPeriod period = KpiPeriod.of(from, to, LocalDate.ofInstant(now, clock.getZone()));
    Instant start = startOf(period);
    Instant end = endOf(period, now);
    Set<UUID> boatsInService =
        boats.findAll().stream()
            .filter(boat -> !OUT_OF_SERVICE.contains(boat.state()))
            .map(Boat::id)
            .collect(Collectors.toSet());
    Data data =
        new Data(
            trips.tripsBetween(start, end),
            tickets.ticketsDueBetween(start, end),
            tickets.repairsClosedBetween(start, end),
            boatsInService,
            rules.current().operatingHours(),
            now);
    return new ServiceKpis(
        summary(period, data),
        period.weeks().stream().map(week -> summary(week, data)).toList(),
        tripsPerDay(period, data),
        boatsInService.size(),
        hours(slaDeadlines.current().deadline(TicketType.REPAIR)));
  }

  /** What the KPIs are computed from; the lists cover the whole period, each week uses its part. */
  private record Data(
      List<Trip> trips,
      List<Ticket> ticketsDue,
      List<Ticket> repairsClosed,
      Set<UUID> boatsInService,
      OperatingHours operatingHours,
      Instant now) {}

  private KpiSummary summary(KpiPeriod period, Data data) {
    Instant start = startOf(period);
    Instant end = endOf(period, data.now());
    int started =
        Math.toIntExact(
            data.trips().stream().filter(trip -> isWithin(trip.startedAt(), start, end)).count());
    List<Ticket> due =
        data.ticketsDue().stream().filter(ticket -> isWithin(ticket.dueAt(), start, end)).toList();
    int inTime = Math.toIntExact(due.stream().filter(KpiService::isClosedInTime).count());
    List<Ticket> repairs =
        data.repairsClosed().stream()
            .filter(ticket -> isWithin(ticket.closedAt(), start, end))
            .toList();
    return new KpiSummary(
        period,
        started,
        (double) started / period.days(),
        utilisation(start, end, data),
        due.size(),
        inTime,
        due.isEmpty() ? null : (double) inTime / due.size(),
        repairs.size(),
        averageRepairHours(repairs, data.operatingHours()));
  }

  /**
   * The trip time of the boats in service within the operating hours, over all their operating
   * time. The trips of a boat that has since left service count on neither side.
   */
  private Double utilisation(Instant start, Instant end, Data data) {
    ZoneId zone = clock.getZone();
    OperatingHours hours = data.operatingHours();
    Duration offered =
        hours.operatingTimeBetween(start, end, zone).multipliedBy(data.boatsInService().size());
    if (offered.isZero()) {
      return null;
    }
    Duration used =
        data.trips().stream()
            .filter(trip -> data.boatsInService().contains(trip.boatId()))
            .map(
                trip ->
                    hours.operatingTimeBetween(
                        later(trip.startedAt(), start),
                        trip.endedAt() == null ? end : earlier(trip.endedAt(), end),
                        zone))
            .reduce(Duration.ZERO, Duration::plus);
    return (double) used.toSeconds() / offered.toSeconds();
  }

  private Double averageRepairHours(List<Ticket> repairs, OperatingHours operatingHours) {
    if (repairs.isEmpty()) {
      return null;
    }
    Duration total =
        repairs.stream()
            .map(
                ticket ->
                    operatingHours.operatingTimeBetween(
                        ticket.openedAt(), ticket.closedAt(), clock.getZone()))
            .reduce(Duration.ZERO, Duration::plus);
    return hours(total) / repairs.size();
  }

  private List<TripsOnDay> tripsPerDay(KpiPeriod period, Data data) {
    Map<LocalDate, Long> counts =
        data.trips().stream()
            .collect(
                Collectors.groupingBy(
                    trip -> LocalDate.ofInstant(trip.startedAt(), clock.getZone()),
                    Collectors.counting()));
    return period
        .from()
        .datesUntil(period.to().plusDays(1))
        .map(day -> new TripsOnDay(day, Math.toIntExact(counts.getOrDefault(day, 0L))))
        .toList();
  }

  /** BR18: closed at its deadline a ticket meets the SLA, a second later it does not. */
  private static boolean isClosedInTime(Ticket ticket) {
    return ticket.closedAt() != null && !ticket.closedAt().isAfter(ticket.dueAt());
  }

  private Instant startOf(KpiPeriod period) {
    return period.from().atStartOfDay(clock.getZone()).toInstant();
  }

  /** The first instant after the period, or now when the period is not over. */
  private Instant endOf(KpiPeriod period, Instant now) {
    return earlier(period.to().plusDays(1).atStartOfDay(clock.getZone()).toInstant(), now);
  }

  private static boolean isWithin(Instant at, Instant start, Instant end) {
    return !at.isBefore(start) && at.isBefore(end);
  }

  private static Instant earlier(Instant a, Instant b) {
    return a.isBefore(b) ? a : b;
  }

  private static Instant later(Instant a, Instant b) {
    return a.isAfter(b) ? a : b;
  }

  private static double hours(Duration duration) {
    return duration.toSeconds() / SECONDS_PER_HOUR;
  }
}
