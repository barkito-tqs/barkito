package pt.ua.tqs.barkito.trips;

import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import pt.ua.tqs.barkito.ApiIntegrationTest;
import pt.ua.tqs.barkito.accounts.models.Role;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;

/** US-38 over HTTP: the end user reports a problem when ending the trip; the operator sees it. */
@Requirement("BRK-61")
class ReportProblemApiIT extends ApiIntegrationTest {

  @Autowired private BoatService boats;

  @Test
  void aProblemReportedWhenEndingTheTripReachesTheRepairTicket() {
    String user = newEndUser();
    saveCard(user);
    UUID boat = availableBoat();
    Map<String, Object> details =
        as(Role.OPERATOR).get("/api/v1/boats/{id}", boat).then().statusCode(200).extract().path("");
    String code = (String) details.get("code");
    UUID dock = UUID.fromString((String) details.get("homeDockId"));
    asEndUser(user)
        .body(Map.of("unlockCode", details.get("unlockCode"), "passengers", 1))
        .post("/api/v1/trips")
        .then()
        .statusCode(201);
    // Telemetry, which arrives over MQTT and not REST, brings the boat back to its dock.
    boats.recordStatus(code, new BoatStatus(80, dock, null, false, true, List.of()));

    asEndUser(user)
        .body(
            Map.of(
                "berthId",
                berthOf(dock),
                "problem",
                Map.of("category", "ENGINE", "note", "Noisy when it speeds up")))
        .post("/api/v1/trips/current/end")
        .then()
        .statusCode(200);

    as(Role.OPERATOR)
        .get("/api/v1/boats/{id}", boat)
        .then()
        .body("state", equalTo("REPAIR_REQUIRED"));
    as(Role.OPERATOR)
        .get("/api/v1/tickets")
        .then()
        .statusCode(200)
        .body("findAll { it.boatId == '%s' }.type".formatted(boat), hasItem("REPAIR"))
        .body(
            "find { it.boatId == '%s' && it.type == 'REPAIR' }.reportedProblem.category"
                .formatted(boat),
            equalTo("ENGINE"))
        .body(
            "find { it.boatId == '%s' && it.type == 'REPAIR' }.reportedProblem.note"
                .formatted(boat),
            equalTo("Noisy when it speeds up"));
  }
}
