package pt.ua.tqs.barkito.reporting.models;

/** The platform's technical metrics for a window, each with its SLO bound and verdict (US-32). */
public record TechnicalMetrics(
    MetricsWindow window,
    TechnicalMetric apiLatencyP95Ms,
    TechnicalMetric apiErrorRate,
    TechnicalMetric findBoatsLatencyP95Ms,
    TechnicalMetric tripLoopLatencyP95Ms,
    TechnicalMetric tripLoopErrorRate,
    TechnicalMetric telemetryLagP95Ms) {}
