package pt.ua.tqs.barkito.reporting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.emptyOrNullString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import io.restassured.path.json.JsonPath;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import pt.ua.tqs.barkito.ApiIntegrationTest;
import pt.ua.tqs.barkito.accounts.models.Role;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.maintenance.models.Ticket;
import pt.ua.tqs.barkito.maintenance.models.TicketStatus;
import pt.ua.tqs.barkito.maintenance.models.TicketType;
import pt.ua.tqs.barkito.maintenance.repository.TicketRepository;
import pt.ua.tqs.barkito.rules.models.RulesOfUse;
import pt.ua.tqs.barkito.trips.models.Trip;
import pt.ua.tqs.barkito.trips.repository.TripRepository;

/**
 * US-31: the client manager reads the KPIs over HTTP. The periods are in March 2025, where no other
 * test stores trips or tickets, because the integration tests share one database.
 */
@Requirement("BRK-73")
class KpiApiIT extends ApiIntegrationTest {

  private static final String KPIS = "/api/v1/kpis";

  @Autowired private TripRepository trips;

  @Autowired private TicketRepository tickets;

  @Test
  void theKpisOfAPeriodComeFromItsTripsAndTickets() {
    UUID boat = availableBoat();
    // Sunday 9 and Monday 10 March 2025; the trips and tickets outside them do not count
    storeTrip(boat, "2025-03-08T10:00", "2025-03-08T11:00");
    storeTrip(boat, "2025-03-09T10:00", "2025-03-09T11:00");
    storeTrip(boat, "2025-03-10T10:00", "2025-03-10T10:30");
    storeTrip(boat, "2025-03-10T21:30", "2025-03-10T22:30");
    storeTrip(boat, "2025-03-11T00:00", "2025-03-11T01:00");
    storeTicket(boat, "2025-03-09T10:00", "2025-03-10T20:00", "2025-03-09T13:00");
    storeTicket(boat, "2025-03-08T10:00", "2025-03-09T20:00", "2025-03-10T09:00");
    storeTicket(boat, "2025-03-10T10:00", "2025-03-11T20:00", "2025-03-11T09:00");

    JsonPath body =
        as(Role.CLIENT_MANAGER)
            .get(KPIS + "?from=2025-03-09&to=2025-03-10")
            .then()
            .statusCode(200)
            .body("from", equalTo("2025-03-09"))
            .body("to", equalTo("2025-03-10"))
            .body("total.trips", equalTo(3))
            .body("total.ticketsDue", equalTo(2))
            .body("total.ticketsClosedInTime", equalTo(1))
            .body("total.repairsClosed", equalTo(2))
            .body("tripsPerDay.day", contains("2025-03-09", "2025-03-10"))
            .body("tripsPerDay.trips", contains(1, 2))
            .body("weeks.from", contains("2025-03-09", "2025-03-10"))
            .body("weeks.trips", contains(1, 2))
            .extract()
            .jsonPath();

    // 2 h within the operating hours, of the 2 x 14 h of each boat in service
    double offered = 28.0 * body.getInt("boatsInService");
    assertThat(body.getDouble("total.utilisation")).isCloseTo(2 / offered, within(1e-6));
    assertThat(body.getDouble("total.availability")).isCloseTo(0.5, within(1e-6));
    // 3 h, and 12 h on the 8th + 14 h on the 9th + 1 h on the 10th
    assertThat(body.getDouble("total.averageRepairHours")).isCloseTo(15, within(1e-6));
    assertThat(body.getDouble("repairDeadlineHours")).isCloseTo(24, within(1e-6));
  }

  @Test
  void aPeriodWithoutTicketsHasNoFigureForThem() {
    as(Role.CLIENT_MANAGER)
        .get(KPIS + "?from=2025-03-20&to=2025-03-20")
        .then()
        .statusCode(200)
        .body("total.trips", equalTo(0))
        .body("total.availability", nullValue())
        .body("total.averageRepairHours", nullValue())
        .body("tripsPerDay", hasSize(1));
  }

  @ParameterizedTest(name = "{0} -> {1}")
  @CsvSource({
    "?from=2025-03-02&to=2025-03-01, 422",
    // the clock of the tests is at 1 December 2026
    "?from=2026-12-01&to=2026-12-02, 422",
    "?from=2025-11-30&to=2026-12-01, 422",
    "?from=2025-03-01, 400",
    "?from=2025-03-01&to=yesterday, 400"
  })
  void anInvalidPeriodIsRefusedWithItsReason(String query, int status) {
    as(Role.CLIENT_MANAGER)
        .get(KPIS + query)
        .then()
        .statusCode(status)
        .body("detail", not(emptyOrNullString()));
  }

  private void storeTrip(UUID boat, String startedAt, String endedAt) {
    Trip trip =
        Trip.start(
            "kpi-user",
            boat,
            BoatType.STANDARD,
            at(startedAt),
            RulesOfUse.DEFAULT_MAX_TRIP_MINUTES,
            Trip.MIN_PASSENGERS);
    trip.endOnTheCanal(at(endedAt), 0);
    trips.save(trip);
  }

  private void storeTicket(UUID boat, String openedAt, String dueAt, String closedAt) {
    tickets.save(
        new Ticket(
            UUID.randomUUID(),
            boat,
            TicketType.REPAIR,
            TicketStatus.CLOSED,
            null,
            at(openedAt),
            at(dueAt),
            null,
            at(closedAt)));
  }

  private static Instant at(String localDateTime) {
    return LocalDateTime.parse(localDateTime).atZone(LISBON).toInstant();
  }
}
