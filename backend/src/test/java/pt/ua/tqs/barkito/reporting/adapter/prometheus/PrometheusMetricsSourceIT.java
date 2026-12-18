package pt.ua.tqs.barkito.reporting.adapter.prometheus;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import java.time.Duration;
import java.util.OptionalDouble;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import pt.ua.tqs.barkito.reporting.models.ApiScope;
import pt.ua.tqs.barkito.reporting.models.MetricsUnavailableException;
import pt.ua.tqs.barkito.reporting.models.MetricsWindow;

@Requirement("BRK-74")
class PrometheusMetricsSourceIT {

  private static final Duration TIMEOUT = Duration.ofMillis(300);
  private static final double PRECISION = 1e-9;

  @RegisterExtension
  static final WireMockExtension wm =
      WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

  private PrometheusMetricsSource source;

  /** Loads the HTTP client, Jackson and WireMock before the short timeout of the tests applies. */
  @BeforeAll
  static void warmUp() {
    wm.stubFor(
        get(urlPathEqualTo("/api/v1/query"))
            .willReturn(
                aResponse()
                    .withStatus(200)
                    .withHeader("Content-Type", "application/json")
                    .withBody(vector("0"))));
    new PrometheusMetricsSource(wm.baseUrl(), Duration.ofSeconds(5))
        .latencyP95Seconds(ApiScope.ALL, MetricsWindow.LAST_DAY);
  }

  @BeforeEach
  void adapterTalksToTheStub() {
    wm.resetAll();
    source = new PrometheusMetricsSource(wm.baseUrl(), TIMEOUT);
  }

  @Test
  void readsTheFindBoatsP95LatencyOfTheWindow() {
    answering(
        "max(histogram_quantile(0.95, sum by (le, uri)"
            + " (rate(http_server_requests_seconds_bucket{method=\"GET\","
            + " uri=\"/api/v1/docks/{dockId}/boats\"}[24h]))))",
        vector("0.18"));

    OptionalDouble reading = source.latencyP95Seconds(ApiScope.FIND_BOATS, MetricsWindow.LAST_DAY);

    assertThat(value(reading)).isCloseTo(0.18, within(PRECISION));
  }

  @Test
  void readsTheTripLoopP95LatencyAsItsWorstStep() {
    answering(
        "max(histogram_quantile(0.95, sum by (le, uri)"
            + " (rate(http_server_requests_seconds_bucket{method=\"POST\","
            + " uri=~\"/api/v1/reservations|/api/v1/trips|/api/v1/trips/current/end\"}[1h]))))",
        vector("0.62"));

    OptionalDouble reading = source.latencyP95Seconds(ApiScope.TRIP_LOOP, MetricsWindow.LAST_HOUR);

    assertThat(value(reading)).isCloseTo(0.62, within(PRECISION));
  }

  @Test
  void readsTheTripLoopErrorRateAsItsWorstStepCountingNoServerErrorsAsZero() {
    String selector =
        "method=\"POST\","
            + " uri=~\"/api/v1/reservations|/api/v1/trips|/api/v1/trips/current/end\"";
    String serverErrors =
        "sum by (uri) (rate(http_server_requests_seconds_count{"
            + selector
            + ", outcome=\"SERVER_ERROR\"}[7d]))";
    String allRequests =
        "sum by (uri) (rate(http_server_requests_seconds_count{" + selector + "}[7d]))";
    answering(
        "max((" + serverErrors + " or " + allRequests + " * 0) / " + allRequests + ")",
        vector("0.004"));

    OptionalDouble reading = source.serverErrorRate(ApiScope.TRIP_LOOP, MetricsWindow.LAST_WEEK);

    assertThat(value(reading)).isCloseTo(0.004, within(PRECISION));
  }

  @Test
  void readsTheApiLatencyAndErrorRateOverAllEndpoints() {
    answering(
        "histogram_quantile(0.95, sum by (le)"
            + " (rate(http_server_requests_seconds_bucket{uri=~\"/api/.*\"}[24h])))",
        vector("0.15"));
    answering(
        "(sum(rate(http_server_requests_seconds_count{uri=~\"/api/.*\","
            + " outcome=\"SERVER_ERROR\"}[24h])) or vector(0))"
            + " / sum(rate(http_server_requests_seconds_count{uri=~\"/api/.*\"}[24h]))",
        vector("0.0"));

    OptionalDouble latency = source.latencyP95Seconds(ApiScope.ALL, MetricsWindow.LAST_DAY);
    OptionalDouble errorRate = source.serverErrorRate(ApiScope.ALL, MetricsWindow.LAST_DAY);

    assertThat(value(latency)).isCloseTo(0.15, within(PRECISION));
    assertThat(value(errorRate)).isCloseTo(0.0, within(PRECISION));
  }

  @Test
  void readsTheTelemetryLagP95() {
    answering(
        "histogram_quantile(0.95, sum by (le)"
            + " (rate(barkito_telemetry_lag_seconds_bucket[24h])))",
        vector("1.2"));

    OptionalDouble reading = source.telemetryLagP95Seconds(MetricsWindow.LAST_DAY);

    assertThat(value(reading)).isCloseTo(1.2, within(PRECISION));
  }

  @Test
  void anEmptyResultIsNothingToMeasure() {
    answering(
        findBoatsLatencyQuery(),
        "{\"status\":\"success\",\"data\":{\"resultType\":\"vector\",\"result\":[]}}");

    assertThat(source.latencyP95Seconds(ApiScope.FIND_BOATS, MetricsWindow.LAST_DAY)).isEmpty();
  }

  @Test
  void nanIsNothingToMeasure() {
    answering(findBoatsLatencyQuery(), vector("NaN"));

    assertThat(source.latencyP95Seconds(ApiScope.FIND_BOATS, MetricsWindow.LAST_DAY)).isEmpty();
  }

  @Test
  void aP95PastTheLargestBucketIsInfinite() {
    answering(findBoatsLatencyQuery(), vector("+Inf"));

    OptionalDouble reading = source.latencyP95Seconds(ApiScope.FIND_BOATS, MetricsWindow.LAST_DAY);

    assertThat(value(reading)).isEqualTo(Double.POSITIVE_INFINITY);
  }

  @Test
  void aQueryErrorIsUnavailable() {
    wm.stubFor(
        get(urlPathEqualTo("/api/v1/query"))
            .willReturn(
                aResponse()
                    .withStatus(400)
                    .withHeader("Content-Type", "application/json")
                    .withBody(
                        "{\"status\":\"error\",\"errorType\":\"bad_data\",\"error\":\"parse"
                            + " error\"}")));

    assertThatThrownBy(() -> source.latencyP95Seconds(ApiScope.FIND_BOATS, MetricsWindow.LAST_DAY))
        .isInstanceOf(MetricsUnavailableException.class);
  }

  @Test
  void aFailingStoreIsUnavailable() {
    wm.stubFor(get(urlPathEqualTo("/api/v1/query")).willReturn(aResponse().withStatus(503)));

    assertThatThrownBy(() -> source.latencyP95Seconds(ApiScope.FIND_BOATS, MetricsWindow.LAST_DAY))
        .isInstanceOf(MetricsUnavailableException.class);
  }

  @Test
  void aSlowStoreIsUnavailable() {
    wm.stubFor(
        get(urlPathEqualTo("/api/v1/query"))
            .willReturn(
                aResponse()
                    .withStatus(200)
                    .withFixedDelay(1000)
                    .withHeader("Content-Type", "application/json")
                    .withBody(vector("0.18"))));

    assertThatThrownBy(() -> source.latencyP95Seconds(ApiScope.FIND_BOATS, MetricsWindow.LAST_DAY))
        .isInstanceOf(MetricsUnavailableException.class);
  }

  @Test
  void anUnreachableStoreIsUnavailable() {
    PrometheusMetricsSource unreachable =
        new PrometheusMetricsSource("http://localhost:1", TIMEOUT);

    assertThatThrownBy(
            () -> unreachable.latencyP95Seconds(ApiScope.FIND_BOATS, MetricsWindow.LAST_DAY))
        .isInstanceOf(MetricsUnavailableException.class);
  }

  private static String findBoatsLatencyQuery() {
    return "max(histogram_quantile(0.95, sum by (le, uri)"
        + " (rate(http_server_requests_seconds_bucket{method=\"GET\","
        + " uri=\"/api/v1/docks/{dockId}/boats\"}[24h]))))";
  }

  private void answering(String query, String body) {
    wm.stubFor(
        get(urlPathEqualTo("/api/v1/query"))
            .withQueryParam("query", equalTo(query))
            .willReturn(
                aResponse()
                    .withStatus(200)
                    .withHeader("Content-Type", "application/json")
                    .withBody(body)));
  }

  private static String vector(String value) {
    return "{\"status\":\"success\",\"data\":{\"resultType\":\"vector\",\"result\":[{\"metric\":{},"
        + "\"value\":[1766000000,\""
        + value
        + "\"]}]}}";
  }

  private static double value(OptionalDouble reading) {
    assertThat(reading).isPresent();
    return reading.getAsDouble();
  }
}
