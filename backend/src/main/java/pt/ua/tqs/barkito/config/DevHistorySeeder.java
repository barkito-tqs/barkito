package pt.ua.tqs.barkito.config;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.application.DockService;
import pt.ua.tqs.barkito.fleet.models.Berth;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.maintenance.models.FieldTechnician;
import pt.ua.tqs.barkito.maintenance.models.SlaPolicy;
import pt.ua.tqs.barkito.maintenance.models.Ticket;
import pt.ua.tqs.barkito.maintenance.models.TicketStatus;
import pt.ua.tqs.barkito.maintenance.models.TicketType;
import pt.ua.tqs.barkito.maintenance.repository.TicketRepository;
import pt.ua.tqs.barkito.rules.models.OperatingHours;
import pt.ua.tqs.barkito.rules.models.RulesOfUse;
import pt.ua.tqs.barkito.trips.models.Trip;
import pt.ua.tqs.barkito.trips.repository.TripRepository;

/**
 * Development data: {@link #DAYS} days of past trips and closed tickets, up to yesterday, so the
 * KPIs of the client manager (US-31) have something to show. Every trip is of the Keycloak user
 * {@code user}, so they follow one another (BR3), and goes from a boat's home dock back to it. At
 * each dock the first seeded boat gets the tickets and the others the trips, so no boat is on a
 * trip during a repair. A few tickets are closed after their SLA deadline (BR18). The tickets have
 * fixed ids, so the history is seeded once per database.
 */
@Component
@Profile({"dev", "demo"})
@Order(DevDockSeeder.ORDER + 2)
public class DevHistorySeeder implements ApplicationRunner {

  /** The id of the Keycloak user {@code user} in barkito-realm.json. */
  static final String CUSTOMER = "92d0b955-6ff9-4b4e-b3de-84cd90a0fa73";

  static final String TICKET_ID_PREFIX = "71c00000-0000-4000-8000-";

  private static final int WEEKS = 5;
  private static final int DAYS_PER_WEEK = 7;
  static final int DAYS = WEEKS * DAYS_PER_WEEK;

  /** The service is busier at the weekend. At most 6, the starts that fit in a day. */
  private static final Map<DayOfWeek, Integer> TRIPS_PER_DAY =
      Map.of(
          DayOfWeek.MONDAY, 2,
          DayOfWeek.TUESDAY, 3,
          DayOfWeek.WEDNESDAY, 2,
          DayOfWeek.THURSDAY, 3,
          DayOfWeek.FRIDAY, 4,
          DayOfWeek.SATURDAY, 6,
          DayOfWeek.SUNDAY, 5);

  private static final LocalTime FIRST_TRIP = LocalTime.of(8, 30);
  private static final Duration BETWEEN_STARTS = Duration.ofHours(2);

  /**
   * A trip starts up to 29 min late and lasts 20 to 79 min, so it ends before the next one starts.
   * The steps are coprime with the ranges, to vary the minutes from one trip to the next.
   */
  private static final int START_DELAY_RANGE = 30;

  private static final int START_DELAY_STEP = 7;
  private static final int MIN_TRIP_MINUTES = 20;
  private static final int TRIP_MINUTES_RANGE = 60;
  private static final int TRIP_MINUTES_STEP = 13;

  /** Well within the 30 minutes a TOW technician has to be on site (BR18). */
  private static final Duration TOW_ARRIVAL = Duration.ofMinutes(20);

  /**
   * A ticket of every week: opened so many days before the end of the week and closed after {@code
   * timeToClose} of operating time, except in the week when it is late.
   */
  private record WeeklyTicket(
      TicketType type,
      int daysBefore,
      LocalTime openedAt,
      Duration timeToClose,
      int lateWeek,
      Duration lateTimeToClose) {}

  /** The week of a ticket that is never late. */
  private static final int NEVER = -1;

  private static final List<WeeklyTicket> WEEKLY_TICKETS =
      List.of(
          new WeeklyTicket(
              TicketType.CHARGE,
              1,
              LocalTime.of(10, 0),
              Duration.ofMinutes(75),
              3,
              Duration.ofMinutes(150)),
          new WeeklyTicket(
              TicketType.RETURN, 2, LocalTime.of(15, 0), Duration.ofHours(3), NEVER, null),
          new WeeklyTicket(
              TicketType.TOW,
              3,
              LocalTime.of(17, 30),
              Duration.ofMinutes(95),
              1,
              Duration.ofMinutes(140)),
          new WeeklyTicket(
              TicketType.REPAIR, 5, LocalTime.of(11, 0), Duration.ofHours(8), NEVER, null),
          new WeeklyTicket(
              TicketType.REPAIR,
              6,
              LocalTime.of(16, 0),
              Duration.ofHours(17),
              2,
              Duration.ofHours(29)));

  private final BoatService boats;
  private final DockService docks;
  private final TripRepository trips;
  private final TicketRepository tickets;
  private final Clock clock;

  public DevHistorySeeder(
      BoatService boats,
      DockService docks,
      TripRepository trips,
      TicketRepository tickets,
      Clock clock) {
    this.boats = boats;
    this.docks = docks;
    this.trips = trips;
    this.tickets = tickets;
    this.clock = clock;
  }

  @Override
  @Transactional
  public void run(ApplicationArguments args) {
    if (tickets.existsById(ticketId(0))) {
      return;
    }
    LocalDate today = LocalDate.now(clock);
    seedTrips(today, seededBoats(false));
    seedTickets(today, seededBoats(true));
  }

  /** The seeded boats that get the tickets, the first of each dock, or the other ones. */
  private List<Boat> seededBoats(boolean withTickets) {
    Map<String, Boat> fleet =
        boats.findAll().stream().collect(Collectors.toMap(Boat::code, Function.identity()));
    int perDock = DevBoatSeeder.TYPES_PER_DOCK.size();
    List<Boat> chosen = new ArrayList<>();
    for (int i = 0; i < DevDockSeeder.DOCKS.size() * perDock; i++) {
      if ((i % perDock == 0) == withTickets) {
        Optional.ofNullable(fleet.get(DevBoatSeeder.codeOf(i + 1))).ifPresent(chosen::add);
      }
    }
    return chosen;
  }

  private void seedTrips(LocalDate today, List<Boat> fleet) {
    ZoneId zone = clock.getZone();
    List<Trip> history = new ArrayList<>();
    for (LocalDate day = today.minusDays(DAYS); day.isBefore(today); day = day.plusDays(1)) {
      for (int i = 0; i < TRIPS_PER_DAY.get(day.getDayOfWeek()); i++) {
        int number = history.size();
        Boat boat = fleet.get(number % fleet.size());
        Instant startedAt =
            day.atTime(FIRST_TRIP)
                .plus(BETWEEN_STARTS.multipliedBy(i))
                .plusMinutes(number * START_DELAY_STEP % START_DELAY_RANGE)
                .atZone(zone)
                .toInstant();
        int minutes = MIN_TRIP_MINUTES + number * TRIP_MINUTES_STEP % TRIP_MINUTES_RANGE;
        Trip trip =
            Trip.start(
                CUSTOMER,
                boat.id(),
                boat.type(),
                startedAt,
                RulesOfUse.DEFAULT_MAX_TRIP_MINUTES,
                Trip.MIN_PASSENGERS,
                boat.homeDockId());
        trip.end(berthOf(boat), startedAt.plus(Duration.ofMinutes(minutes)), 0);
        history.add(trip);
      }
    }
    trips.saveAll(history);
  }

  /** The boat's own berth, or the first of its home dock when it is away. */
  private UUID berthOf(Boat boat) {
    return boat.berthId()
        .or(
            () ->
                docks
                    .findById(boat.homeDockId())
                    .flatMap(dock -> dock.berths().stream().findFirst())
                    .map(Berth::id))
        .orElseThrow();
  }

  private void seedTickets(LocalDate today, List<Boat> fleet) {
    ZoneId zone = clock.getZone();
    OperatingHours hours = OperatingHours.DEFAULT;
    List<FieldTechnician> technicians = DevTechnicianSeeder.SEEDED_TECHNICIANS;
    List<Ticket> history = new ArrayList<>();
    for (int week = 0; week < WEEKS; week++) {
      for (WeeklyTicket weekly : WEEKLY_TICKETS) {
        int number = history.size();
        Instant openedAt =
            today
                .minusDays((long) week * DAYS_PER_WEEK + weekly.daysBefore())
                .atTime(weekly.openedAt())
                .atZone(zone)
                .toInstant();
        SlaPolicy policy = SlaPolicy.DEFAULTS.get(weekly.type());
        Ticket ticket =
            new Ticket(
                ticketId(number),
                fleet.get(number % fleet.size()).id(),
                weekly.type(),
                TicketStatus.OPEN,
                technicians.get(number % technicians.size()).id(),
                openedAt,
                policy.dueAt(openedAt, hours, zone),
                policy.onSiteDueAt(openedAt).orElse(null),
                null);
        if (weekly.type() == TicketType.TOW) {
          ticket.recordArrival(openedAt.plus(TOW_ARRIVAL));
        }
        Duration timeToClose =
            week == weekly.lateWeek() ? weekly.lateTimeToClose() : weekly.timeToClose();
        ticket.close(hours.addOperatingTime(openedAt, timeToClose, zone));
        history.add(ticket);
      }
    }
    tickets.saveAll(history);
  }

  private static UUID ticketId(int number) {
    return UUID.fromString(TICKET_ID_PREFIX + "%012d".formatted(number));
  }
}
