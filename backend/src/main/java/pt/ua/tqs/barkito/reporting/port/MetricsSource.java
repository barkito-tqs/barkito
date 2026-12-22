package pt.ua.tqs.barkito.reporting.port;

import java.util.OptionalDouble;
import pt.ua.tqs.barkito.reporting.models.ApiScope;
import pt.ua.tqs.barkito.reporting.models.MetricsUnavailableException;
import pt.ua.tqs.barkito.reporting.models.MetricsWindow;

/**
 * The metrics store, as the reporting module sees it (US-32). An empty result is nothing to
 * measure; {@code Double.POSITIVE_INFINITY} is a p95 past the largest histogram bucket. Each method
 * throws {@link MetricsUnavailableException} when the store cannot answer.
 */
public interface MetricsSource {

  /** API latency p95 in seconds over the window. */
  OptionalDouble latencyP95Seconds(ApiScope scope, MetricsWindow window);

  /** Share of 5xx over all requests, from 0 to 1, over the window. */
  OptionalDouble serverErrorRate(ApiScope scope, MetricsWindow window);

  /** Telemetry lag p95 in seconds over the window. */
  OptionalDouble telemetryLagP95Seconds(MetricsWindow window);
}
