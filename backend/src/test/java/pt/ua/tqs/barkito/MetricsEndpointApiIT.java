package pt.ua.tqs.barkito;

import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;

import java.util.Arrays;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import pt.ua.tqs.barkito.accounts.models.Role;

/**
 * SLO3 over HTTP: only the admin reads the metrics, where the telemetry lag is published; health
 * stays public. A {@code @WebMvcTest} does not load the actuator, so this runs the whole
 * application.
 */
class MetricsEndpointApiIT extends ApiIntegrationTest {

  private static final String METRICS = "/actuator/metrics";
  private static final String LAG = METRICS + "/barkito.telemetry.lag";

  static Stream<Role> rolesOtherThanAdmin() {
    return Arrays.stream(Role.values()).filter(role -> role != Role.ADMIN);
  }

  @Test
  void theAdminReadsTheMetricsAndTheTelemetryLagAmongThem() {
    as(Role.ADMIN)
        .get(METRICS)
        .then()
        .statusCode(200)
        .body("names", hasItem("barkito.telemetry.lag"));
    as(Role.ADMIN).get(LAG).then().statusCode(200).body("name", equalTo("barkito.telemetry.lag"));
  }

  /**
   * SLO3 is a p95: the timer publishes it as its own meter, so the admin reads it there and not
   * among the timer's COUNT, TOTAL_TIME and MAX.
   */
  @Test
  void theAdminReadsTheP95OfTheTelemetryLag() {
    as(Role.ADMIN)
        .get(METRICS)
        .then()
        .statusCode(200)
        .body("names", hasItem("barkito.telemetry.lag.percentile"));
    as(Role.ADMIN)
        .queryParam("tag", "phi:0.95")
        .get(METRICS + "/barkito.telemetry.lag.percentile")
        .then()
        .statusCode(200)
        .body("measurements[0].statistic", equalTo("VALUE"))
        .body("baseUnit", equalTo("seconds"));
  }

  @ParameterizedTest
  @MethodSource("rolesOtherThanAdmin")
  void everyOtherRoleIsRefusedWith403(Role role) {
    as(role).get(METRICS).then().statusCode(403);
    as(role).get(LAG).then().statusCode(403);
  }

  @Test
  void aRequestWithoutATokenIsRefusedWith401() {
    anonymous().get(METRICS).then().statusCode(401);
    anonymous().get(LAG).then().statusCode(401);
  }

  @Test
  void healthStaysPublic() {
    anonymous().get("/actuator/health").then().statusCode(200);
  }
}
