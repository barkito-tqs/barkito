package pt.ua.tqs.barkito.trips;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import pt.ua.tqs.barkito.ApiIntegrationTest;
import pt.ua.tqs.barkito.accounts.models.Role;
import pt.ua.tqs.barkito.trips.application.UnlockAttempts;

/** US-12 over HTTP: an end user unlocks a boat with the code below its QR code. */
@Requirement("BRK-52")
class UnlockApiIT extends ApiIntegrationTest {

  /** The code printed below the boat's QR code, as the operator sees it to print it. */
  private String unlockCodeOf(UUID boat) {
    return as(Role.OPERATOR)
        .get("/api/v1/boats/{id}", boat)
        .then()
        .statusCode(200)
        .body("unlockCode", notNullValue())
        .extract()
        .path("unlockCode");
  }

  private io.restassured.response.ValidatableResponse unlock(
      String user, String code, int passengers) {
    return asEndUser(user)
        .body(Map.of("unlockCode", code, "passengers", passengers))
        .post("/api/v1/trips")
        .then();
  }

  @Test
  void anEndUserUnlocksAnAvailableBoatAndStartsATrip() {
    String user = newEndUser();
    saveCard(user);
    UUID boat = availableBoat();

    unlock(user, unlockCodeOf(boat), 3)
        .statusCode(201)
        .body("boatId", equalTo(boat.toString()))
        .body("status", equalTo("IN_PROGRESS"))
        .body("passengers", equalTo(3));

    asEndUser(user).get("/api/v1/trips/current").then().statusCode(200);
    as(Role.OPERATOR)
        .get("/api/v1/boats/{id}", boat)
        .then()
        .statusCode(200)
        .body("state", equalTo("IN_USE"));
  }

  @Test
  void anUnknownCodeIsRefusedWith404() {
    String user = newEndUser();
    saveCard(user);
    UUID boat = availableBoat();
    String code = unlockCodeOf(boat);
    String other = code.equals("000000") ? "000001" : "000000";

    unlock(user, other, 1).statusCode(404);

    as(Role.OPERATOR)
        .get("/api/v1/boats/{id}", boat)
        .then()
        .statusCode(200)
        .body("state", equalTo("AVAILABLE"));
  }

  @Test
  void aBoatReservedByAnotherUserIsRefusedWith409AndStaysReserved() {
    String owner = newEndUser();
    saveCard(owner);
    String user = newEndUser();
    saveCard(user);
    UUID boat = availableBoat();
    asEndUser(owner)
        .body(Map.of("boatId", boat))
        .post("/api/v1/reservations")
        .then()
        .statusCode(201);

    unlock(user, unlockCodeOf(boat), 1).statusCode(409);

    as(Role.OPERATOR)
        .get("/api/v1/boats/{id}", boat)
        .then()
        .statusCode(200)
        .body("state", equalTo("RESERVED"));
  }

  @Test
  void endUserResponsesNeverCarryTheUnlockCode() {
    String user = newEndUser();
    saveCard(user);
    UUID boat = availableBoat();
    String code = unlockCodeOf(boat);
    String dock =
        as(Role.OPERATOR).get("/api/v1/boats/{id}", boat).then().extract().path("homeDockId");

    asEndUser(user)
        .get("/api/v1/docks/{dockId}/boats", dock)
        .then()
        .statusCode(200)
        .body("id", hasItem(boat.toString()))
        .body(not(containsString("unlockCode")))
        .body(not(containsString(code)));
    unlock(user, code, 1).statusCode(201).body(not(containsString(code)));
    asEndUser(user)
        .get("/api/v1/trips/current")
        .then()
        .statusCode(200)
        .body(not(containsString("unlockCode")))
        .body(not(containsString(code)));
  }

  @Test
  void fiveInvalidCodesMakeTheUserWaitEvenForAValidOne() {
    String user = newEndUser();
    saveCard(user);
    UUID boat = availableBoat();
    String valid = unlockCodeOf(boat);
    String invalid = valid.equals("000000") ? "000001" : "000000";
    for (int i = 0; i < UnlockAttempts.MAX_INVALID_CODES; i++) {
      unlock(user, invalid, 1).statusCode(404);
    }

    unlock(user, valid, 1).statusCode(429);

    as(Role.OPERATOR)
        .get("/api/v1/boats/{id}", boat)
        .then()
        .statusCode(200)
        .body("state", equalTo("AVAILABLE"));
  }
}
