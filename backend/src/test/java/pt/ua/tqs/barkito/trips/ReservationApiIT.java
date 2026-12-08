package pt.ua.tqs.barkito.trips;

import static org.hamcrest.Matchers.equalTo;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import pt.ua.tqs.barkito.ApiIntegrationTest;
import pt.ua.tqs.barkito.accounts.models.Role;

/** US-10 and US-11 over HTTP: an end user reserves a boat and cancels the reservation. */
@Requirement("BRK-50")
class ReservationApiIT extends ApiIntegrationTest {

  private String reserve(String user, UUID boat) {
    return asEndUser(user)
        .body(Map.of("boatId", boat))
        .post("/api/v1/reservations")
        .then()
        .statusCode(201)
        .extract()
        .path("id");
  }

  @Test
  void aReservationHoldsTheBoatForFifteenMinutes() {
    String user = newEndUser();
    saveCard(user);
    UUID boat = availableBoat();
    Instant now = clock.instant();

    String id = reserve(user, boat);

    asEndUser(user)
        .get("/api/v1/reservations/current")
        .then()
        .statusCode(200)
        .body("id", equalTo(id))
        .body("boatId", equalTo(boat.toString()))
        .body("status", equalTo("ACTIVE"))
        .body("expiresAt", equalTo(now.plus(Duration.ofMinutes(15)).toString()));
    as(Role.OPERATOR)
        .get("/api/v1/boats/{id}", boat)
        .then()
        .statusCode(200)
        .body("state", equalTo("RESERVED"));
  }

  @Test
  @Requirement("BRK-51")
  void cancellingPaysTheStartedMinutesAndFreesTheBoat() {
    String user = newEndUser();
    saveCard(user);
    UUID boat = availableBoat();
    String id = reserve(user, boat);
    clock.set(clock.instant().plus(Duration.ofMinutes(4)).plusSeconds(20));

    asEndUser(user)
        .post("/api/v1/reservations/{id}/cancel", id)
        .then()
        .statusCode(200)
        .body("status", equalTo("CANCELLED"))
        .body("endReason", equalTo("CANCELLED_BY_USER"))
        .body("holdFeeCents", equalTo(125));

    asEndUser(user).get("/api/v1/reservations/current").then().statusCode(404);
    as(Role.OPERATOR)
        .get("/api/v1/boats/{id}", boat)
        .then()
        .statusCode(200)
        .body("state", equalTo("AVAILABLE"));
  }

  @Test
  void withoutACardTheBoatCannotBeReserved() {
    String user = newEndUser();
    UUID boat = availableBoat();

    asEndUser(user)
        .body(Map.of("boatId", boat))
        .post("/api/v1/reservations")
        .then()
        .statusCode(422);
  }

  @Test
  void aUserWithAnActiveReservationCannotReserveASecondBoat() {
    String user = newEndUser();
    saveCard(user);
    reserve(user, availableBoat());

    asEndUser(user)
        .body(Map.of("boatId", availableBoat()))
        .post("/api/v1/reservations")
        .then()
        .statusCode(409);
  }

  @Test
  void aBoatReservedBySomeoneElseCannotBeReserved() {
    String first = newEndUser();
    String second = newEndUser();
    saveCard(first);
    saveCard(second);
    UUID boat = availableBoat();
    reserve(first, boat);

    asEndUser(second)
        .body(Map.of("boatId", boat))
        .post("/api/v1/reservations")
        .then()
        .statusCode(409);
  }

  @Test
  @Requirement("BRK-51")
  void aUserCannotCancelSomeoneElsesReservation() {
    String owner = newEndUser();
    String other = newEndUser();
    saveCard(owner);
    String id = reserve(owner, availableBoat());

    asEndUser(other).post("/api/v1/reservations/{id}/cancel", id).then().statusCode(404);
    asEndUser(owner)
        .get("/api/v1/reservations/current")
        .then()
        .statusCode(200)
        .body("status", equalTo("ACTIVE"));
  }

  @Test
  void anUnknownBoatCannotBeReserved() {
    String user = newEndUser();
    saveCard(user);

    asEndUser(user)
        .body(Map.of("boatId", UUID.randomUUID()))
        .post("/api/v1/reservations")
        .then()
        .statusCode(404);
  }

  @Test
  @Requirement("BRK-41")
  void reservationsNeedAToken() {
    anonymous().get("/api/v1/reservations/current").then().statusCode(401);
  }

  @Test
  @Requirement("BRK-41")
  void anOperatorCannotReserve() {
    as(Role.OPERATOR)
        .body(Map.of("boatId", UUID.randomUUID()))
        .post("/api/v1/reservations")
        .then()
        .statusCode(403);
  }
}
