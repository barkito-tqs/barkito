package pt.ua.tqs.barkito;

import static org.hamcrest.Matchers.matchesRegex;

import org.junit.jupiter.api.Test;
import pt.ua.tqs.barkito.accounts.models.Role;

/**
 * BRK-1264: Prometheus scrapes {@code /actuator/prometheus} without a token inside the Compose
 * network, to chart the API latency, the error rate per endpoint and the telemetry lag in Grafana.
 * A {@code @WebMvcTest} does not load the actuator, so this runs the whole application, with the
 * metrics export on, which {@link ApiIntegrationTest} sets.
 */
class PrometheusEndpointApiIT extends ApiIntegrationTest {

  private static final String PROMETHEUS = "/actuator/prometheus";

  @Test
  void prometheusScrapesWithoutAToken() {
    anonymous()
        .get(PROMETHEUS)
        .then()
        .statusCode(200)
        .body(matchesRegex(seriesLine("barkito_telemetry_lag_seconds_bucket", "le=\"2\\.0\"")));
  }

  @Test
  void theLatencyOfEachApiEndpointIsAHistogramWithItsOutcome() {
    as(Role.OPERATOR).get("/api/v1/docks").then().statusCode(200);

    anonymous()
        .get(PROMETHEUS)
        .then()
        .statusCode(200)
        .body(
            matchesRegex(
                seriesLine(
                    "http_server_requests_seconds_bucket",
                    "outcome=\"SUCCESS\"[^}\\n]*uri=\"/api/v1/docks\"")));
  }

  /**
   * A pattern for one line of the scrape: the series, then labels (sorted alphabetically, with le
   * last) that include the given ones in order.
   */
  private static String seriesLine(String series, String labels) {
    return "(?ms).*^" + series + "\\{[^}\\n]*" + labels + "[^}\\n]*\\} [^\\n]*$.*";
  }
}
