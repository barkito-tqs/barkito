package pt.ua.tqs.barkito.trips;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.hamcrest.Matchers.equalTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import pt.ua.tqs.barkito.ApiIntegrationTest;
import pt.ua.tqs.barkito.accounts.models.Role;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.Position;
import pt.ua.tqs.barkito.trips.port.LowBatteryNotice;
import pt.ua.tqs.barkito.trips.port.TripNotifier;

/** US-08, BR7: a low-battery warning that fails never loses the telemetry reading. */
@Requirement("BRK-49")
class LowBatteryReadingIT extends ApiIntegrationTest {

  @Autowired private BoatService boats;

  @MockitoBean private TripNotifier notifier;

  @Test
  void aWarningThatFailsKeepsTheReading() {
    String user = newEndUser();
    saveCard(user);
    UUID boat = availableBoat();
    Map<String, Object> details =
        as(Role.OPERATOR).get("/api/v1/boats/{id}", boat).then().statusCode(200).extract().path("");
    String code = (String) details.get("code");
    asEndUser(user)
        .body(Map.of("unlockCode", details.get("unlockCode"), "passengers", 1))
        .post("/api/v1/trips")
        .then()
        .statusCode(201);
    doThrow(new IllegalStateException("the broker is down"))
        .when(notifier)
        .lowBatteryWarning(anyString(), any(LowBatteryNotice.class));

    assertThatCode(
            () ->
                boats.recordStatus(
                    code,
                    new BoatStatus(15, null, new Position(40.64, -8.65), false, false, List.of())))
        .doesNotThrowAnyException();

    as(Role.OPERATOR)
        .get("/api/v1/boats/{id}", boat)
        .then()
        .statusCode(200)
        .body("status.batteryPercent", equalTo(15));
  }
}
