package pt.ua.tqs.barkito;

import static io.restassured.RestAssured.given;

import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import io.restassured.specification.RequestSpecification;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.context.ImportTestcontainers;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import pt.ua.tqs.barkito.accounts.models.Role;
import pt.ua.tqs.barkito.bdd.DevTokens;
import pt.ua.tqs.barkito.bdd.TestClock;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.reporting.StubMetricsSource;
import pt.ua.tqs.barkito.trips.application.OvertimeWarningJob;
import pt.ua.tqs.barkito.trips.application.ReservationExpiryJob;

/**
 * Base of the API integration tests (BRK-415): the whole application runs on a random port against
 * PostgreSQL in Testcontainers, and the tests send real HTTP requests with REST Assured and real
 * dev tokens, so the requests go through security, validation, the controllers and the database.
 * The clock is set to 10:00 in Lisbon, inside opening hours (BR6), and the expiry and overtime
 * warning jobs are off. Every test removes what it stored, because the integration tests share one
 * database. BRK-1264: the metrics export is on, as in production (a {@code @SpringBootTest} turns
 * it off otherwise), here and not in a single test class: one separate context would push the
 * context cache past its limit, and closing a context closes the shared PostgreSQL container.
 * BRK-74: the metrics store is a stub, so no test reaches a local Prometheus.
 */
@AutoConfigureMetrics
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {ReservationExpiryJob.ENABLED + "=false", OvertimeWarningJob.ENABLED + "=false"})
@ImportTestcontainers(PostgresTestcontainer.class)
@Import(ApiIntegrationTest.TenOClock.class)
public abstract class ApiIntegrationTest {

  protected static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");

  @Value("${local.server.port}")
  private int port;

  @Autowired protected TestClock clock;

  @Autowired private DevTokens tokens;

  @Autowired private BoatService boatService;

  @Autowired private JdbcTemplate jdbc;

  private final List<UUID> createdDocks = new ArrayList<>();
  private final List<String> createdBoatCodes = new ArrayList<>();
  private final List<String> createdSubjects = new ArrayList<>();

  @TestConfiguration
  static class TenOClock {
    @Bean
    @Primary
    TestClock apiTestClock() {
      return new TestClock(LISBON);
    }

    @Bean
    @Primary
    StubMetricsSource stubMetricsSource() {
      return new StubMetricsSource();
    }
  }

  @BeforeEach
  void tenOClock() {
    clock.set(LocalDate.of(2026, 12, 1).atTime(10, 0).atZone(LISBON).toInstant());
  }

  @AfterEach
  void removeWhatTheTestStored() {
    for (String code : createdBoatCodes) {
      // A trip started from a reservation refers to it (US-12), so trips go first.
      jdbc.update(
          "delete from payment where trip_id in (select id from trip where boat_id"
              + " in (select id from boat where code = ?))",
          code);
      jdbc.update("delete from trip where boat_id in (select id from boat where code = ?)", code);
      jdbc.update(
          "delete from payment where reservation_id in (select id from reservation where boat_id"
              + " in (select id from boat where code = ?))",
          code);
      jdbc.update(
          "delete from reservation where boat_id in (select id from boat where code = ?)", code);
      // A boat that went to repair has a ticket (US-21, US-38), and its notes refer to it.
      jdbc.update(
          "delete from ticket_note where ticket_id in (select id from ticket where boat_id"
              + " in (select id from boat where code = ?))",
          code);
      jdbc.update("delete from ticket where boat_id in (select id from boat where code = ?)", code);
      jdbc.update("delete from boat where code = ?", code);
    }
    for (UUID dock : createdDocks) {
      jdbc.update("delete from berth where dock_id = ?", dock);
      jdbc.update("delete from dock where id = ?", dock);
    }
    for (String subject : createdSubjects) {
      jdbc.update("delete from customer where idp_subject = ?", subject);
    }
  }

  /** A request without a token. */
  protected RequestSpecification anonymous() {
    return given().port(port).contentType(ContentType.JSON);
  }

  /** A request from the dev user of a role. */
  protected RequestSpecification as(Role role) {
    return anonymous().header(HttpHeaders.AUTHORIZATION, tokens.bearer(role));
  }

  /** A request from an end user of the test's own, removed after the test. */
  protected RequestSpecification asEndUser(String subject) {
    return anonymous().header(HttpHeaders.AUTHORIZATION, tokens.bearer(Role.END_USER, subject));
  }

  /** A new end user subject, removed after the test. */
  protected String newEndUser() {
    String subject = "api-user-" + UUID.randomUUID();
    createdSubjects.add(subject);
    return subject;
  }

  /** A boat code no other test uses (codes have at most 16 characters). */
  protected String newBoatCode() {
    String code = "API-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
    createdBoatCodes.add(code);
    return code;
  }

  /** Registers a dock with one berth through the API, as the operator. */
  protected UUID registerDock() {
    String id =
        as(Role.OPERATOR)
            .body(
                Map.of(
                    "name",
                    "API dock " + UUID.randomUUID(),
                    "district",
                    "Centre",
                    "latitude",
                    40.64,
                    "longitude",
                    -8.65,
                    "berthCount",
                    1))
            .post("/api/v1/docks")
            .then()
            .statusCode(201)
            .extract()
            .path("id");
    UUID dock = UUID.fromString(id);
    createdDocks.add(dock);
    return dock;
  }

  /** The id of the only berth of a dock. */
  protected UUID berthOf(UUID dock) {
    return UUID.fromString(
        as(Role.OPERATOR)
            .get("/api/v1/docks/{id}", dock)
            .then()
            .statusCode(200)
            .extract()
            .path("berths[0].id"));
  }

  /** Registers a Standard boat through the API, as the operator; it starts INACTIVE. */
  protected UUID registerBoat(String code, UUID dock) {
    return UUID.fromString(
        as(Role.OPERATOR)
            .body(Map.of("code", code, "type", "STANDARD", "homeDockId", dock))
            .post("/api/v1/boats")
            .then()
            .statusCode(201)
            .extract()
            .path("id"));
  }

  /**
   * The boat reports, as its telemetry would, that it is at the dock, locked and plugged in at 80
   * %. Telemetry reaches the application through MQTT, not the REST API, so it is recorded here.
   */
  protected void reportPluggedInAt(String code, UUID dock) {
    boatService.recordStatus(code, new BoatStatus(80, dock, null, true, true, List.of()));
  }

  /** The operator activates the boat in the berth (US-05, BR19). */
  protected ValidatableResponse activate(UUID boat, UUID berth) {
    return as(Role.OPERATOR)
        .contentType(ContentType.JSON)
        .body(Map.of("berthId", berth.toString()))
        .post("/api/v1/boats/{id}/activation", boat)
        .then();
  }

  /** A Standard boat that is AVAILABLE, set up through the API as an operator would. */
  protected UUID availableBoat() {
    UUID dock = registerDock();
    String code = newBoatCode();
    UUID boat = registerBoat(code, dock);
    reportPluggedInAt(code, dock);
    activate(boat, berthOf(dock)).statusCode(200);
    return boat;
  }

  /** Saves a card for the end user through the API, with the fake payment gateway (US-16). */
  protected void saveCard(String subject) {
    String setupId =
        asEndUser(subject)
            .post("/api/v1/payment-method/setup-intent")
            .then()
            .statusCode(201)
            .extract()
            .path("setupId");
    asEndUser(subject)
        .body(Map.of("setupId", setupId))
        .put("/api/v1/payment-method")
        .then()
        .statusCode(200);
  }
}
