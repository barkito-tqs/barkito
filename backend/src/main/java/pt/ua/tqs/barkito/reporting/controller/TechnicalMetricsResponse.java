package pt.ua.tqs.barkito.reporting.controller;

import io.swagger.v3.oas.annotations.media.Schema;
import pt.ua.tqs.barkito.reporting.models.TechnicalMetric;
import pt.ua.tqs.barkito.reporting.models.TechnicalMetrics;

/** The technical metrics of a window, as the API returns them (US-32). */
public record TechnicalMetricsResponse(
    @Schema(description = "The window: 1h, 24h or 7d") String window,
    MetricResponse apiLatencyP95Ms,
    MetricResponse apiErrorRate,
    MetricResponse findBoatsLatencyP95Ms,
    MetricResponse tripLoopLatencyP95Ms,
    MetricResponse tripLoopErrorRate,
    MetricResponse telemetryLagP95Ms) {

  /** One figure: its value, its SLO bound when it has one, and whether it meets it. */
  public record MetricResponse(
      @Schema(
              description = "Null when nothing was measured or the p95 is past the largest bucket",
              nullable = true)
          Double value,
      @Schema(description = "Null when the figure has no SLO", nullable = true) Double bound,
      @Schema(
              description =
                  "Null when there is nothing to measure; true when strictly under the bound",
              nullable = true)
          Boolean met) {

    static MetricResponse from(TechnicalMetric metric) {
      Double value =
          metric.value() != null && Double.isInfinite(metric.value()) ? null : metric.value();
      return new MetricResponse(value, metric.bound(), metric.met());
    }
  }

  static TechnicalMetricsResponse from(TechnicalMetrics metrics) {
    return new TechnicalMetricsResponse(
        metrics.window().code(),
        MetricResponse.from(metrics.apiLatencyP95Ms()),
        MetricResponse.from(metrics.apiErrorRate()),
        MetricResponse.from(metrics.findBoatsLatencyP95Ms()),
        MetricResponse.from(metrics.tripLoopLatencyP95Ms()),
        MetricResponse.from(metrics.tripLoopErrorRate()),
        MetricResponse.from(metrics.telemetryLagP95Ms()));
  }
}
