package pt.ua.tqs.barkito.reporting.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import pt.ua.tqs.barkito.reporting.StubMetricsSource;
import pt.ua.tqs.barkito.reporting.models.ApiScope;
import pt.ua.tqs.barkito.reporting.models.MetricsUnavailableException;
import pt.ua.tqs.barkito.reporting.models.MetricsWindow;
import pt.ua.tqs.barkito.reporting.models.TechnicalMetric;
import pt.ua.tqs.barkito.reporting.models.TechnicalMetrics;

@Requirement("BRK-74")
class TechnicalMetricsServiceTest {

  private static final double PRECISION = 1e-9;

  private final StubMetricsSource stub = new StubMetricsSource();
  private final TechnicalMetricsService service = new TechnicalMetricsService(stub);

  @BeforeEach
  void resetStore() {
    stub.reset();
  }

  @Test
  void theFiguresComeFromTheMetricsStoreInMilliseconds() {
    stub.answer(ApiScope.ALL, 0.150, 0.002);
    stub.answer(ApiScope.FIND_BOATS, 0.180, 0.0);
    stub.answer(ApiScope.TRIP_LOOP, 0.620, 0.004);
    stub.answerTelemetryLag(1.2);

    TechnicalMetrics metrics = service.metrics(MetricsWindow.LAST_DAY);

    assertThat(metrics.apiLatencyP95Ms().value()).isCloseTo(150.0, within(PRECISION));
    assertThat(metrics.apiLatencyP95Ms().bound()).isNull();
    assertThat(metrics.apiLatencyP95Ms().met()).isNull();
    assertThat(metrics.apiErrorRate().value()).isCloseTo(0.002, within(PRECISION));
    assertThat(metrics.apiErrorRate().bound()).isNull();
    assertThat(metrics.apiErrorRate().met()).isNull();
    assertThat(metrics.findBoatsLatencyP95Ms().value()).isCloseTo(180.0, within(PRECISION));
    assertThat(metrics.findBoatsLatencyP95Ms().bound()).isCloseTo(300.0, within(PRECISION));
    assertThat(metrics.findBoatsLatencyP95Ms().met()).isTrue();
    assertThat(metrics.tripLoopLatencyP95Ms().value()).isCloseTo(620.0, within(PRECISION));
    assertThat(metrics.tripLoopLatencyP95Ms().bound()).isCloseTo(500.0, within(PRECISION));
    assertThat(metrics.tripLoopLatencyP95Ms().met()).isFalse();
    assertThat(metrics.tripLoopErrorRate().value()).isCloseTo(0.004, within(PRECISION));
    assertThat(metrics.tripLoopErrorRate().bound()).isCloseTo(0.01, within(PRECISION));
    assertThat(metrics.tripLoopErrorRate().met()).isTrue();
    assertThat(metrics.telemetryLagP95Ms().value()).isCloseTo(1200.0, within(PRECISION));
    assertThat(metrics.telemetryLagP95Ms().bound()).isCloseTo(2000.0, within(PRECISION));
    assertThat(metrics.telemetryLagP95Ms().met()).isTrue();
    assertThat(metrics.window()).isEqualTo(MetricsWindow.LAST_DAY);
    assertThat(stub.windowsAsked()).containsOnly(MetricsWindow.LAST_DAY);
  }

  @Test
  void aFigureExactlyAtItsBoundBreaksItsSlo() {
    stub.answer(ApiScope.FIND_BOATS, 0.300, 0.0);
    stub.answer(ApiScope.TRIP_LOOP, 0.500, 0.01);
    stub.answerTelemetryLag(2.0);

    TechnicalMetrics metrics = service.metrics(MetricsWindow.LAST_DAY);

    assertThat(metrics.findBoatsLatencyP95Ms().met()).isFalse();
    assertThat(metrics.tripLoopLatencyP95Ms().met()).isFalse();
    assertThat(metrics.tripLoopErrorRate().met()).isFalse();
    assertThat(metrics.telemetryLagP95Ms().met()).isFalse();
  }

  @Test
  void aFigureJustUnderItsBoundMeetsItsSlo() {
    stub.answer(ApiScope.FIND_BOATS, 0.299, 0.0);

    TechnicalMetrics metrics = service.metrics(MetricsWindow.LAST_DAY);

    assertThat(metrics.findBoatsLatencyP95Ms().met()).isTrue();
  }

  @Test
  void aFigureWithNothingToMeasureIsNull() {
    TechnicalMetrics metrics = service.metrics(MetricsWindow.LAST_HOUR);

    assertThat(
            new TechnicalMetric[] {
              metrics.apiLatencyP95Ms(),
              metrics.apiErrorRate(),
              metrics.findBoatsLatencyP95Ms(),
              metrics.tripLoopLatencyP95Ms(),
              metrics.tripLoopErrorRate(),
              metrics.telemetryLagP95Ms()
            })
        .allSatisfy(
            metric -> {
              assertThat(metric.value()).isNull();
              assertThat(metric.met()).isNull();
            });
    assertThat(metrics.findBoatsLatencyP95Ms().bound()).isCloseTo(300.0, within(PRECISION));
    assertThat(metrics.tripLoopLatencyP95Ms().bound()).isCloseTo(500.0, within(PRECISION));
    assertThat(metrics.tripLoopErrorRate().bound()).isCloseTo(0.01, within(PRECISION));
    assertThat(metrics.telemetryLagP95Ms().bound()).isCloseTo(2000.0, within(PRECISION));
  }

  @Test
  void aP95PastTheLargestBucketBreaksItsSlo() {
    stub.answer(ApiScope.TRIP_LOOP, Double.POSITIVE_INFINITY, 0.0);

    TechnicalMetrics metrics = service.metrics(MetricsWindow.LAST_DAY);

    assertThat(metrics.tripLoopLatencyP95Ms().met()).isFalse();
  }

  @Test
  void anUnreachableStoreIsReported() {
    stub.becomeUnreachable();

    assertThatThrownBy(() -> service.metrics(MetricsWindow.LAST_HOUR))
        .isInstanceOf(MetricsUnavailableException.class);
  }
}
