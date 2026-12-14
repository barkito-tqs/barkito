package pt.ua.tqs.barkito.fleet;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.nullValue;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import pt.ua.tqs.barkito.ApiIntegrationTest;
import pt.ua.tqs.barkito.accounts.models.Role;

/** US-04, US-05, US-06 over HTTP: the operator registers docks and boats and activates them. */
@Requirement("BRK-42")
class FleetApiIT extends ApiIntegrationTest {

  @Test
  void aRegisteredBoatStartsInactiveAndIsListed() {
    UUID dock = registerDock();
    String code = newBoatCode();

    UUID boat = registerBoat(code, dock);

    as(Role.OPERATOR)
        .get("/api/v1/boats/{id}", boat)
        .then()
        .statusCode(200)
        .body("code", equalTo(code))
        .body("type", equalTo("STANDARD"))
        .body("state", equalTo("INACTIVE"))
        .body("homeDockId", equalTo(dock.toString()));
    as(Role.OPERATOR).get("/api/v1/boats").then().statusCode(200).body("code", hasItem(code));
  }

  @Test
  @Requirement("BRK-44")
  void aBoatPluggedInAtADockIsActivatedInTheChosenBerthAndBecomesAvailable() {
    UUID dock = registerDock();
    String code = newBoatCode();
    UUID boat = registerBoat(code, dock);
    reportPluggedInAt(code, dock);
    UUID berth = berthOf(dock);

    activate(boat, berth)
        .statusCode(200)
        .body("state", equalTo("AVAILABLE"))
        .body("berthId", equalTo(berth.toString()));
  }

  /** US-06: retired for a reason, the boat leaves its berth, and both are stored. */
  @Test
  @Requirement("BRK-48")
  void aRetiredBoatLeavesItsBerthAndKeepsItsReason() {
    UUID boat = availableBoat();
    as(Role.OPERATOR).post("/api/v1/boats/{id}/deactivation", boat).then().statusCode(200);

    as(Role.OPERATOR)
        .body(Map.of("reason", "LOST"))
        .post("/api/v1/boats/{id}/retirement", boat)
        .then()
        .statusCode(200);

    as(Role.OPERATOR)
        .get("/api/v1/boats/{id}", boat)
        .then()
        .statusCode(200)
        .body("state", equalTo("RETIRED"))
        .body("retirementReason", equalTo("LOST"))
        .body("berthId", nullValue());
  }

  @Test
  @Requirement("BRK-44")
  void aBoatThatHasNotReportedADockCannotBeActivated() {
    UUID dock = registerDock();
    UUID boat = registerBoat(newBoatCode(), dock);

    activate(boat, berthOf(dock)).statusCode(409);
  }

  @Test
  void aSecondBoatWithTheSameCodeIsRefused() {
    UUID dock = registerDock();
    String code = newBoatCode();
    registerBoat(code, dock);

    as(Role.OPERATOR)
        .body(Map.of("code", code, "type", "XL", "homeDockId", dock))
        .post("/api/v1/boats")
        .then()
        .statusCode(409);
  }

  @Test
  void aBoatWithoutACodeIsRefused() {
    as(Role.OPERATOR)
        .body(Map.of("code", " ", "type", "STANDARD", "homeDockId", registerDock()))
        .post("/api/v1/boats")
        .then()
        .statusCode(400);
  }

  @Test
  void aBoatOfAnUnknownDockIsRefused() {
    as(Role.OPERATOR)
        .body(Map.of("code", newBoatCode(), "type", "STANDARD", "homeDockId", UUID.randomUUID()))
        .post("/api/v1/boats")
        .then()
        .statusCode(404);
  }

  @Test
  @Requirement("BRK-43")
  void aDockWithMoreThanTenBerthsIsRefused() {
    as(Role.OPERATOR)
        .body(
            Map.of(
                "name",
                "API dock " + UUID.randomUUID(),
                "latitude",
                40.64,
                "longitude",
                -8.65,
                "berthCount",
                11))
        .post("/api/v1/docks")
        .then()
        .statusCode(422);
  }

  @Test
  void anUnknownBoatIsNotFound() {
    as(Role.OPERATOR).get("/api/v1/boats/{id}", UUID.randomUUID()).then().statusCode(404);
  }

  @Test
  @Requirement("BRK-41")
  void theFleetNeedsAToken() {
    anonymous().get("/api/v1/boats").then().statusCode(401);
  }

  @Test
  @Requirement("BRK-41")
  void anEndUserCannotRegisterABoat() {
    as(Role.END_USER)
        .body(Map.of("code", newBoatCode(), "type", "STANDARD", "homeDockId", UUID.randomUUID()))
        .post("/api/v1/boats")
        .then()
        .statusCode(403);
  }

  /** US-41: a berth out of service is no longer offered as free, and comes back once fixed. */
  @Test
  @Requirement("BRK-3003")
  void aBerthOutOfServiceIsNoLongerFree() {
    UUID dock = registerDock();
    as(Role.OPERATOR).body(Map.of("count", 1)).post("/api/v1/docks/{id}/berths", dock);
    UUID first = berthOf(dock);

    as(Role.OPERATOR)
        .body(Map.of("inService", false))
        .put("/api/v1/docks/{dock}/berths/{berth}/service", dock, first)
        .then()
        .statusCode(200)
        .body("berthsInService", equalTo(1))
        .body("berths.find { it.number == 1 }.inService", equalTo(false));
    as(Role.OPERATOR)
        .get("/api/v1/docks/{id}/free-berths", dock)
        .then()
        .statusCode(200)
        .body("number", contains(2));

    as(Role.OPERATOR)
        .body(Map.of("inService", true))
        .put("/api/v1/docks/{dock}/berths/{berth}/service", dock, first)
        .then()
        .statusCode(200)
        .body("berthsInService", equalTo(2));
  }

  @Test
  @Requirement("BRK-3003")
  void aBerthChangeWithoutTheNewStateIsRefused() {
    UUID dock = registerDock();

    as(Role.OPERATOR)
        .body(Map.of())
        .put("/api/v1/docks/{dock}/berths/{berth}/service", dock, berthOf(dock))
        .then()
        .statusCode(400);
  }
}
