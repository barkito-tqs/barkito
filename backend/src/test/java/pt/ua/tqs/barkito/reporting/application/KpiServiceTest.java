package pt.ua.tqs.barkito.reporting.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.maintenance.application.SlaService;
import pt.ua.tqs.barkito.maintenance.application.TicketService;
import pt.ua.tqs.barkito.maintenance.models.SlaDeadlines;
import pt.ua.tqs.barkito.maintenance.models.Ticket;
import pt.ua.tqs.barkito.maintenance.models.TicketStatus;
import pt.ua.tqs.barkito.maintenance.models.TicketType;
import pt.ua.tqs.barkito.reporting.models.KpiSummary;
import pt.ua.tqs.barkito.reporting.models.ServiceKpis;
import pt.ua.tqs.barkito.reporting.models.TripsOnDay;
import pt.ua.tqs.barkito.rules.application.RulesService;
import pt.ua.tqs.barkito.rules.models.RulesOfUse;
import pt.ua.tqs.barkito.trips.application.TripService;
import pt.ua.tqs.barkito.trips.models.Trip;

/** US-31: each KPI over a period. The operating hours are 08:00 to 22:00, 14 hours a day. */
@Requirement("BRK-73")
class KpiServiceTest {

  private static final ZoneId ZONE = ZoneId.of("Europe/Lisbon");
  private static final double PRECISION = 1e-9;

  /** The boat of the trips, in service unless a test says otherwise. */
  private static final UUID BOAT = UUID.randomUUID();

  private static final LocalDate MONDAY = LocalDate.of(2026, 11, 23);

  private final TripService trips = mock(TripService.class);
  private final TicketService tickets = mock(TicketService.class);
  private final BoatService boats = mock(BoatService.class);
  private final RulesService rules = mock(RulesService.class);
  private final SlaService slaDeadlines = mock(SlaService.class);

  @BeforeEach
  void oneBoatInServiceUnderTheDefaultRules() {
    fleetOf(BoatState.AVAILABLE);
    when(rules.current()).thenReturn(RulesOfUse.DEFAULT);
    when(slaDeadlines.current()).thenReturn(SlaDeadlines.DEFAULT);
  }

  @Test
  void utilisationIsTheTripTimeOverTheOperatingTimeOfTheBoatsInService() {
    fleetOf(BoatState.AVAILABLE, BoatState.REPAIR_REQUIRED, BoatState.INACTIVE, BoatState.RETIRED);
    tripsAre(
        trip("2026-11-23T10:00", "2026-11-23T11:24"), trip("2026-11-23T12:00", "2026-11-23T13:24"));

    ServiceKpis kpis = kpis(MONDAY, MONDAY);

    // 2 h 48 min of the 2 x 14 h of the two boats in service
    assertThat(kpis.boatsInService()).isEqualTo(2);
    assertThat(kpis.total().utilisation()).isCloseTo(0.1, within(PRECISION));
  }

  @Test
  void theTripsOfABoatNoLongerInServiceDoNotCountInTheUtilisation() {
    fleetOf(BoatState.RETIRED, BoatState.AVAILABLE);
    tripsAre(trip("2026-11-23T10:00", "2026-11-23T11:24"));

    KpiSummary total = kpis(MONDAY, MONDAY).total();

    assertThat(total.utilisation()).isCloseTo(0, within(PRECISION));
    assertThat(total.trips()).as("it is still a trip of that day").isEqualTo(1);
  }

  @Test
  void onlyTheTripTimeWithinTheOperatingHoursAndThePeriodCounts() {
    tripsAre(
        // half an hour before closing, one hour after it
        trip("2026-11-23T21:30", "2026-11-23T23:00"),
        // started the day before the period and ended in it, at 08:54
        trip("2026-11-22T21:00", "2026-11-23T08:54"));

    KpiSummary total = kpis(MONDAY, MONDAY).total();

    assertThat(total.utilisation()).isCloseTo(0.1, within(PRECISION));
    assertThat(total.trips()).as("a trip counts on the day it starts").isEqualTo(1);
  }

  @Test
  void aPeriodThatIncludesTodayCountsUntilNow() {
    tripsAre(trip("2026-11-23T14:18", null));

    // 42 min of the 7 h since the opening
    assertThat(kpis(MONDAY, MONDAY, "2026-11-23T15:00").total().utilisation())
        .isCloseTo(0.1, within(PRECISION));
  }

  @Test
  void theTripsAreCountedOnTheLisbonDayTheyStart() {
    LocalDate summerDay = LocalDate.of(2026, 7, 1);
    tripsAre(
        // 23:30 UTC of 30 June
        trip("2026-07-01T00:30", "2026-07-01T00:40"),
        trip("2026-07-01T10:00", "2026-07-01T10:10"),
        trip("2026-07-03T10:00", "2026-07-03T10:10"));

    ServiceKpis kpis = kpis(summerDay, summerDay.plusDays(2));

    assertThat(kpis.tripsPerDay())
        .containsExactly(
            new TripsOnDay(summerDay, 2),
            new TripsOnDay(summerDay.plusDays(1), 0),
            new TripsOnDay(summerDay.plusDays(2), 1));
    assertThat(kpis.total().tripsPerDay()).isCloseTo(1, within(PRECISION));
  }

  @ParameterizedTest(name = "due at 12:00, closed at {0} -> availability {1}")
  @CsvSource({"2026-11-23T12:00:00, 1", "2026-11-23T12:00:01, 0"})
  void aTicketClosedByItsDeadlineMeetsTheSla(String closedAt, double availability) {
    ticketsDueAre(ticket(TicketType.CHARGE, "2026-11-23T10:00", "2026-11-23T12:00", closedAt));

    assertThat(kpis(MONDAY, MONDAY).total().availability())
        .isCloseTo(availability, within(PRECISION));
  }

  @Test
  void anOverdueTicketStillOpenMissesTheSla() {
    ticketsDueAre(
        ticket(TicketType.CHARGE, "2026-11-23T10:00", "2026-11-23T12:00", "2026-11-23T11:00"),
        ticket(TicketType.TOW, "2026-11-23T10:00", "2026-11-23T12:00", null));

    KpiSummary total = kpis(MONDAY, MONDAY).total();

    assertThat(total.ticketsDue()).isEqualTo(2);
    assertThat(total.ticketsClosedInTime()).isEqualTo(1);
    assertThat(total.availability()).isCloseTo(0.5, within(PRECISION));
  }

  @Test
  void theTimeToRepairIsTheAverageInOperatingHoursBesideTheCurrentDeadline() {
    repairsClosedAre(
        ticket(TicketType.REPAIR, "2026-11-23T10:00", "2026-11-24T20:00", "2026-11-23T14:00"),
        // 1 h before closing and 1 h after opening
        ticket(TicketType.REPAIR, "2026-11-22T21:00", "2026-11-24T17:00", "2026-11-23T09:00"));

    ServiceKpis kpis = kpis(MONDAY, MONDAY);

    assertThat(kpis.total().repairsClosed()).isEqualTo(2);
    assertThat(kpis.total().averageRepairHours()).isCloseTo(3, within(PRECISION));
    assertThat(kpis.repairDeadlineHours()).isCloseTo(24, within(PRECISION));
  }

  @Test
  void eachWeekHasItsOwnKpisCutAtTheEndsOfThePeriod() {
    // Saturday to Monday: two days of one week and one of the next
    LocalDate saturday = LocalDate.of(2026, 11, 21);
    tripsAre(
        trip("2026-11-21T10:00", "2026-11-21T12:48"), trip("2026-11-23T10:00", "2026-11-23T11:24"));
    ticketsDueAre(
        ticket(TicketType.CHARGE, "2026-11-22T10:00", "2026-11-22T12:00", "2026-11-22T11:00"),
        ticket(TicketType.CHARGE, "2026-11-23T10:00", "2026-11-23T12:00", "2026-11-23T13:00"));
    repairsClosedAre(
        ticket(TicketType.REPAIR, "2026-11-23T10:00", "2026-11-24T20:00", "2026-11-23T12:00"));

    List<KpiSummary> weeks = kpis(saturday, MONDAY).weeks();

    assertThat(weeks).hasSize(2);
    KpiSummary first = weeks.get(0);
    assertThat(first.period().from()).isEqualTo(saturday);
    assertThat(first.period().to()).isEqualTo(saturday.plusDays(1));
    assertThat(first.trips()).isEqualTo(1);
    assertThat(first.utilisation()).isCloseTo(0.1, within(PRECISION));
    assertThat(first.availability()).isCloseTo(1, within(PRECISION));
    assertThat(first.averageRepairHours()).isNull();
    KpiSummary second = weeks.get(1);
    assertThat(second.period().from()).isEqualTo(MONDAY);
    assertThat(second.period().to()).isEqualTo(MONDAY);
    assertThat(second.trips()).isEqualTo(1);
    assertThat(second.utilisation()).isCloseTo(0.1, within(PRECISION));
    assertThat(second.availability()).isCloseTo(0, within(PRECISION));
    assertThat(second.averageRepairHours()).isCloseTo(2, within(PRECISION));
  }

  @Test
  void withoutDataThereIsNoFigureRatherThanZero() {
    fleetOf(BoatState.RETIRED);

    KpiSummary total = kpis(MONDAY, MONDAY).total();

    assertThat(total.utilisation()).isNull();
    assertThat(total.availability()).isNull();
    assertThat(total.averageRepairHours()).isNull();
    assertThat(total.trips()).isZero();
  }

  private ServiceKpis kpis(LocalDate from, LocalDate to) {
    return kpis(from, to, "2026-12-14T10:00");
  }

  private ServiceKpis kpis(LocalDate from, LocalDate to, String now) {
    return new KpiService(trips, tickets, boats, rules, slaDeadlines, Clock.fixed(at(now), ZONE))
        .kpis(from, to);
  }

  private void fleetOf(BoatState... states) {
    List<Boat> fleet =
        List.of(states).stream()
            .map(
                state -> {
                  Boat boat = mock(Boat.class);
                  when(boat.state()).thenReturn(state);
                  when(boat.id()).thenReturn(state == states[0] ? BOAT : UUID.randomUUID());
                  return boat;
                })
            .toList();
    when(boats.findAll()).thenReturn(fleet);
  }

  private void tripsAre(Trip... all) {
    when(trips.tripsBetween(any(), any())).thenReturn(List.of(all));
  }

  private void ticketsDueAre(Ticket... all) {
    when(tickets.ticketsDueBetween(any(), any())).thenReturn(List.of(all));
  }

  private void repairsClosedAre(Ticket... all) {
    when(tickets.repairsClosedBetween(any(), any())).thenReturn(List.of(all));
  }

  private static Trip trip(String startedAt, String endedAt) {
    Trip trip =
        Trip.start(
            "user",
            BOAT,
            BoatType.STANDARD,
            at(startedAt),
            RulesOfUse.DEFAULT_MAX_TRIP_MINUTES,
            Trip.MIN_PASSENGERS);
    if (endedAt != null) {
      trip.endOnTheCanal(at(endedAt), 0);
    }
    return trip;
  }

  private static Ticket ticket(TicketType type, String openedAt, String dueAt, String closedAt) {
    return new Ticket(
        UUID.randomUUID(),
        UUID.randomUUID(),
        type,
        closedAt == null ? TicketStatus.OPEN : TicketStatus.CLOSED,
        null,
        at(openedAt),
        at(dueAt),
        null,
        closedAt == null ? null : at(closedAt));
  }

  private static Instant at(String localDateTime) {
    return LocalDateTime.parse(localDateTime).atZone(ZONE).toInstant();
  }
}
