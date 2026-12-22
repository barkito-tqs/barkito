package pt.ua.tqs.barkito.reporting.application;

import org.springframework.stereotype.Service;
import pt.ua.tqs.barkito.reporting.models.ApiScope;
import pt.ua.tqs.barkito.reporting.models.MetricsWindow;
import pt.ua.tqs.barkito.reporting.models.TechnicalMetric;
import pt.ua.tqs.barkito.reporting.models.TechnicalMetrics;
import pt.ua.tqs.barkito.reporting.port.MetricsSource;

/**
 * US-32: the platform's technical metrics over a window, read through the MetricsSource port. The
 * figures are API latency p95, API error rate and telemetry lag, two of them aggregated over every
 * API request and four bounded by SLO1 to SLO3.
 */
@Service
public class TechnicalMetricsService {

  /** SLO1: finding boats under 300 ms (p95). */
  private static final double FIND_BOATS_LATENCY_BOUND_MS = 300.0;

  /** SLO2: each trip loop step under 500 ms (p95). */
  private static final double TRIP_LOOP_LATENCY_BOUND_MS = 500.0;

  /** SLO2: each trip loop step under 1 % server errors. */
  private static final double TRIP_LOOP_ERROR_RATE_BOUND = 0.01;

  /** SLO3: telemetry lag under 2 s (p95). */
  private static final double TELEMETRY_LAG_BOUND_MS = 2000.0;

  private static final double MILLIS_PER_SECOND = 1000.0;
  private static final double RATIO = 1.0;

  private final MetricsSource metrics;

  public TechnicalMetricsService(MetricsSource metrics) {
    this.metrics = metrics;
  }

  /** The technical metrics of the window; the first store failure propagates. */
  public TechnicalMetrics metrics(MetricsWindow window) {
    return new TechnicalMetrics(
        window,
        TechnicalMetric.of(
            metrics.latencyP95Seconds(ApiScope.ALL, window), MILLIS_PER_SECOND, null),
        TechnicalMetric.of(metrics.serverErrorRate(ApiScope.ALL, window), RATIO, null),
        TechnicalMetric.of(
            metrics.latencyP95Seconds(ApiScope.FIND_BOATS, window),
            MILLIS_PER_SECOND,
            FIND_BOATS_LATENCY_BOUND_MS),
        TechnicalMetric.of(
            metrics.latencyP95Seconds(ApiScope.TRIP_LOOP, window),
            MILLIS_PER_SECOND,
            TRIP_LOOP_LATENCY_BOUND_MS),
        TechnicalMetric.of(
            metrics.serverErrorRate(ApiScope.TRIP_LOOP, window), RATIO, TRIP_LOOP_ERROR_RATE_BOUND),
        TechnicalMetric.of(
            metrics.telemetryLagP95Seconds(window), MILLIS_PER_SECOND, TELEMETRY_LAG_BOUND_MS));
  }
}
