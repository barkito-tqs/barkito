package pt.ua.tqs.barkito.maintenance;

import static org.hamcrest.Matchers.equalTo;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import pt.ua.tqs.barkito.ApiIntegrationTest;
import pt.ua.tqs.barkito.accounts.models.Role;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;

/** US-28, BR18: the client manager reads and changes the SLA deadlines over HTTP. */
@Requirement("BRK-70")
class SlaDeadlineApiIT extends ApiIntegrationTest {

  private static final String SLA_DEADLINES = "/api/v1/sla-deadlines";

  @Autowired private BoatService boatService;

  @Autowired private JdbcTemplate jdbc;

  private String faultyBoat;

  private static Map<String, Object> deadlines(int tow, int repair) {
    return Map.of(
        "deadlineMinutes", Map.of("TOW", tow, "CHARGE", 120, "RETURN", 240, "REPAIR", repair));
  }

  /** Runs before the boats are removed: a ticket refers to its boat. */
  @AfterEach
  void backToTheDefaults() {
    if (faultyBoat != null) {
      jdbc.update(
          "delete from ticket where boat_id in (select id from boat where code = ?)", faultyBoat);
    }
    as(Role.CLIENT_MANAGER).body(deadlines(120, 1440)).put(SLA_DEADLINES).then().statusCode(200);
  }

  @Test
  void theBr18DefaultsAreServedInMinutes() {
    as(Role.CLIENT_MANAGER)
        .get(SLA_DEADLINES)
        .then()
        .statusCode(200)
        .body("deadlineMinutes.TOW", equalTo(120))
        .body("deadlineMinutes.CHARGE", equalTo(120))
        .body("deadlineMinutes.RETURN", equalTo(240))
        .body("deadlineMinutes.REPAIR", equalTo(1440));
  }

  @Test
  void aTowDeadlineOf31MinutesIsStoredAnd30IsRefusedWith422() {
    as(Role.CLIENT_MANAGER).body(deadlines(31, 1440)).put(SLA_DEADLINES).then().statusCode(200);

    as(Role.CLIENT_MANAGER).body(deadlines(30, 1440)).put(SLA_DEADLINES).then().statusCode(422);

    as(Role.CLIENT_MANAGER)
        .get(SLA_DEADLINES)
        .then()
        .statusCode(200)
        .body("deadlineMinutes.TOW", equalTo(31));
  }

  @Test
  void onlyTheClientManagerChangesThem() {
    as(Role.OPERATOR).body(deadlines(60, 60)).put(SLA_DEADLINES).then().statusCode(403);
    anonymous().body(deadlines(60, 60)).put(SLA_DEADLINES).then().statusCode(401);
  }

  /** Opened at 10:00 with 24 operating hours (08:00–22:00): due the next day at 20:00. */
  @Test
  void anOpenTicketKeepsItsDeadlineWhenTheDeadlinesChange() {
    UUID dock = registerDock();
    faultyBoat = newBoatCode();
    registerBoat(faultyBoat, dock);
    reportPluggedInAt(faultyBoat, dock);
    activate(boatIdOf(faultyBoat), berthOf(dock)).statusCode(200);
    boatService.recordStatus(
        faultyBoat, new BoatStatus(80, dock, null, true, true, List.of("MOTOR_OVERHEAT")));

    as(Role.CLIENT_MANAGER).body(deadlines(120, 60)).put(SLA_DEADLINES).then().statusCode(200);

    as(Role.OPERATOR)
        .get("/api/v1/tickets")
        .then()
        .statusCode(200)
        .body(
            "find { it.boatId == '%s' }.dueAt".formatted(boatIdOf(faultyBoat)),
            equalTo("2026-12-02T20:00:00Z"));
  }

  private UUID boatIdOf(String code) {
    return jdbc.queryForObject("select id from boat where code = ?", UUID.class, code);
  }
}
