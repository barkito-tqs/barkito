package pt.ua.tqs.barkito.trips;

import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;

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

/** US-29 over HTTP: after a trip, the end user sees it among their past trips. */
@Requirement("BRK-71")
class UserDashboardApiIT extends ApiIntegrationTest {

  @Autowired private BoatService boats;

  @Test
  void anEndedTripShowsItsDocksAndItsPrice() {
    String user = newEndUser();
    saveCard(user);
    UUID boat = availableBoat();
    Map<String, Object> details =
        as(Role.OPERATOR).get("/api/v1/boats/{id}", boat).then().statusCode(200).extract().path("");
    String code = (String) details.get("code");
    UUID dock = UUID.fromString((String) details.get("homeDockId"));
    String dockName =
        as(Role.OPERATOR).get("/api/v1/docks/{id}", dock).then().extract().path("name");
    asEndUser(user)
        .body(Map.of("unlockCode", details.get("unlockCode"), "passengers", 1))
        .post("/api/v1/trips")
        .then()
        .statusCode(201);
    // Telemetry, which arrives over MQTT and not REST, brings the boat back to its dock.
    boats.recordStatus(code, new BoatStatus(80, dock, null, false, true, List.of()));
    asEndUser(user)
        .body(Map.of("berthId", berthOf(dock)))
        .post("/api/v1/trips/current/end")
        .then()
        .statusCode(200);

    asEndUser(user)
        .get("/api/v1/trips")
        .then()
        .statusCode(200)
        .body("", hasSize(1))
        .body("[0].boatCode", equalTo(code))
        .body("[0].startDock", equalTo(dockName))
        .body("[0].endDock", equalTo(dockName))
        .body("[0].endedAt", notNullValue())
        .body("[0].price.unlockCents", equalTo(100))
        .body("[0].price.normalMinutes", equalTo(1))
        .body("[0].price.totalCents", equalTo(150));
  }

  @Test
  void aNewEndUserHasNoPastTrips() {
    asEndUser(newEndUser()).get("/api/v1/trips").then().statusCode(200).body("", empty());
  }
}
