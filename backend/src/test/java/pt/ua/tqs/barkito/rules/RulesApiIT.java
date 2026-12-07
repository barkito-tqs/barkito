package pt.ua.tqs.barkito.rules;

import static org.hamcrest.Matchers.equalTo;

import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import pt.ua.tqs.barkito.ApiIntegrationTest;
import pt.ua.tqs.barkito.accounts.models.Role;

/** US-26: the client manager reads and changes the rules of use over HTTP. */
class RulesApiIT extends ApiIntegrationTest {

  private static Map<String, Object> rules(
      int maxTripMinutes, String opensAt, String closesAt, int standardAge, int xlAge) {
    return Map.of(
        "maxTripMinutes",
        maxTripMinutes,
        "opensAt",
        opensAt,
        "closesAt",
        closesAt,
        "minDriverAge",
        Map.of("STANDARD", standardAge, "XL", xlAge));
  }

  @AfterEach
  void backToTheDefaults() {
    as(Role.CLIENT_MANAGER)
        .body(rules(90, "08:00", "22:00", 18, 21))
        .put("/api/v1/rules-of-use")
        .then()
        .statusCode(200);
  }

  @Test
  void theDefaultsAreServed() {
    as(Role.CLIENT_MANAGER)
        .get("/api/v1/rules-of-use")
        .then()
        .statusCode(200)
        .body("maxTripMinutes", equalTo(90))
        .body("opensAt", equalTo("08:00"))
        .body("closesAt", equalTo("22:00"))
        .body("minDriverAge.STANDARD", equalTo(18))
        .body("minDriverAge.XL", equalTo(21));
  }

  @Test
  void aChangeIsReadBack() {
    as(Role.CLIENT_MANAGER)
        .body(rules(120, "09:00", "20:00", 19, 23))
        .put("/api/v1/rules-of-use")
        .then()
        .statusCode(200);

    as(Role.CLIENT_MANAGER)
        .get("/api/v1/rules-of-use")
        .then()
        .statusCode(200)
        .body("maxTripMinutes", equalTo(120))
        .body("opensAt", equalTo("09:00"))
        .body("closesAt", equalTo("20:00"))
        .body("minDriverAge.STANDARD", equalTo(19))
        .body("minDriverAge.XL", equalTo(23));
  }

  @Test
  void valuesOutsideTheLimitsAreRefusedWith422() {
    as(Role.CLIENT_MANAGER)
        .body(rules(10, "08:00", "22:00", 18, 21))
        .put("/api/v1/rules-of-use")
        .then()
        .statusCode(422);

    as(Role.CLIENT_MANAGER)
        .get("/api/v1/rules-of-use")
        .then()
        .statusCode(200)
        .body("maxTripMinutes", equalTo(90));
  }
}
