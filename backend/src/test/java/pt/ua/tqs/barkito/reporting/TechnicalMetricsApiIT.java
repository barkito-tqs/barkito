package pt.ua.tqs.barkito.reporting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import io.restassured.path.json.JsonPath;
import io.restassured.response.ValidatableResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import pt.ua.tqs.barkito.ApiIntegrationTest;
import pt.ua.tqs.barkito.accounts.models.Role;
import pt.ua.tqs.barkito.reporting.models.ApiScope;
import pt.ua.tqs.barkito.reporting.models.MetricsWindow;

/** US-32: the client manager reads the technical metrics over HTTP, from the stubbed store. */
@Requirement("BRK-74")
class TechnicalMetricsApiIT extends ApiIntegrationTest {

  private static final String METRICS = "/api/v1/technical-metrics";
  private static final double PRECISION = 1e-6;

  @Autowired private StubMetricsSource metrics;

  @AfterEach
  void resetMetricsStore() {
    metrics.reset();
  }

  @Test
  void theClientManagerReadsTheMetricsOfTheChosenWindow() {
    metrics.answer(ApiScope.ALL, 0.150, 0.002);
    metrics.answer(ApiScope.FIND_BOATS, 0.180, 0.0);
    metrics.answer(ApiScope.TRIP_LOOP, 0.620, 0.004);
    metrics.answerTelemetryLag(1.2);

    ValidatableResponse response =
        as(Role.CLIENT_MANAGER)
            .get(METRICS + "?window=7d")
            .then()
            .statusCode(200)
            .body("window", equalTo("7d"))
            .body("findBoatsLatencyP95Ms.met", equalTo(true))
            .body("tripLoopLatencyP95Ms.met", equalTo(false))
            .body("apiLatencyP95Ms.bound", nullValue())
            .body("apiLatencyP95Ms.met", nullValue());
    JsonPath body = response.extract().jsonPath();
    assertThat(body.getDouble("findBoatsLatencyP95Ms.value")).isCloseTo(180.0, within(PRECISION));
    assertThat(body.getDouble("findBoatsLatencyP95Ms.bound")).isCloseTo(300.0, within(PRECISION));
    assertThat(metrics.windowsAsked()).containsOnly(MetricsWindow.LAST_WEEK);
  }

  @Test
  void theWindowIsTheLast24HoursByDefault() {
    as(Role.CLIENT_MANAGER).get(METRICS).then().statusCode(200).body("window", equalTo("24h"));

    assertThat(metrics.windowsAsked()).containsOnly(MetricsWindow.LAST_DAY);
  }

  @Test
  void aWindowWithNothingToMeasureHasNullFigures() {
    JsonPath body =
        as(Role.CLIENT_MANAGER)
            .get(METRICS + "?window=24h")
            .then()
            .statusCode(200)
            .body("telemetryLagP95Ms.value", nullValue())
            .body("telemetryLagP95Ms.met", nullValue())
            .extract()
            .jsonPath();

    assertThat(body.getDouble("telemetryLagP95Ms.bound")).isCloseTo(2000.0, within(PRECISION));
  }

  @Test
  void aP95PastTheLargestBucketIsBrokenWithNoValue() {
    metrics.answer(ApiScope.TRIP_LOOP, Double.POSITIVE_INFINITY, 0.0);

    as(Role.CLIENT_MANAGER)
        .get(METRICS + "?window=24h")
        .then()
        .statusCode(200)
        .body("tripLoopLatencyP95Ms.value", nullValue())
        .body("tripLoopLatencyP95Ms.met", equalTo(false));
  }

  @Test
  void anUnknownWindowIsRefused() {
    as(Role.CLIENT_MANAGER)
        .get(METRICS + "?window=30d")
        .then()
        .statusCode(400)
        .body("detail", equalTo("The window must be 1h, 24h or 7d."));
  }

  @Test
  void anUnreachableMetricsStoreIs503() {
    metrics.becomeUnreachable();

    as(Role.CLIENT_MANAGER)
        .get(METRICS + "?window=24h")
        .then()
        .statusCode(503)
        .body("detail", equalTo("The metrics store cannot be reached. Try again in a moment."));
  }
}
