package pt.ua.tqs.barkito.fleet;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import io.restassured.response.ValidatableResponse;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import pt.ua.tqs.barkito.ApiIntegrationTest;
import pt.ua.tqs.barkito.accounts.models.Role;

/** US-27 over HTTP: the client manager sets how many boats each dock takes (BR14). */
@Requirement("BRK-69")
class BerthLimitApiIT extends ApiIntegrationTest {

  @Autowired private JdbcTemplate database;

  private ValidatableResponse setLimit(UUID dock, int limit) {
    return as(Role.CLIENT_MANAGER)
        .body(Map.of("limit", limit))
        .put("/api/v1/docks/{id}/berth-limit", dock)
        .then();
  }

  /** The dock as a new request reads it, in a path for {@code body}. */
  private static String of(UUID dock, String field) {
    return "find { it.id == '%s' }.%s".formatted(dock, field);
  }

  private ValidatableResponse theLimits() {
    return as(Role.CLIENT_MANAGER).get("/api/v1/docks/berth-limits").then().statusCode(200);
  }

  @Test
  void reducingBelowTheMooredBoatsKeepsThemAvailable() {
    UUID dock = registerDock();
    String code = newBoatCode();
    UUID boat = registerBoat(code, dock);
    reportPluggedInAt(code, dock);
    activate(boat, berthOf(dock)).statusCode(200);

    setLimit(dock, 0).statusCode(200).body("berthLimit", equalTo(0));

    theLimits()
        .body(of(dock, "berthLimit"), equalTo(0))
        .body(of(dock, "mooredBoats"), equalTo(1))
        .body(of(dock, "freeBerths"), equalTo(0));
    as(Role.OPERATOR)
        .get("/api/v1/boats/{id}", boat)
        .then()
        .statusCode(200)
        .body("state", equalTo("AVAILABLE"));
  }

  @Test
  void moreThanThePhysicalBerthsIs422AndChangesNothing() {
    UUID dock = registerDock();

    setLimit(dock, 2).statusCode(422);

    theLimits().body(of(dock, "berthLimit"), equalTo(1));
  }

  @Test
  void raisingTheLimitDoesNotReopenABerthOutOfService() {
    UUID dock = registerDock();
    as(Role.OPERATOR)
        .body(Map.of("count", 1))
        .post("/api/v1/docks/{id}/berths", dock)
        .then()
        .statusCode(201);
    // No endpoint takes a berth out of service yet.
    database.update("update berth set in_service = false where dock_id = ? and number = 2", dock);
    setLimit(dock, 1).statusCode(200);

    setLimit(dock, 2).statusCode(200).body("freeBerths", equalTo(1));

    as(Role.OPERATOR)
        .get("/api/v1/docks/{id}", dock)
        .then()
        .statusCode(200)
        .body("berths.inService", contains(true, false));
    as(Role.OPERATOR)
        .get("/api/v1/docks/{id}/free-berths", dock)
        .then()
        .statusCode(200)
        .body("number", contains(1));
  }
}
