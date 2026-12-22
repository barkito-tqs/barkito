package pt.ua.tqs.barkito.reporting;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import pt.ua.tqs.barkito.reporting.models.ApiScope;
import pt.ua.tqs.barkito.reporting.models.MetricsUnavailableException;
import pt.ua.tqs.barkito.reporting.models.MetricsWindow;
import pt.ua.tqs.barkito.reporting.port.MetricsSource;

/**
 * A metrics store for tests: each scope has an optional latency p95 and error rate, the telemetry
 * lag is separate, and it can become unreachable. A null answer is nothing to measure.
 */
public class StubMetricsSource implements MetricsSource {

  private static final String UNAVAILABLE =
      "The metrics store cannot be reached. Try again in a moment.";

  private final Map<ApiScope, Double> latencies = new EnumMap<>(ApiScope.class);
  private final Map<ApiScope, Double> errorRates = new EnumMap<>(ApiScope.class);
  private final List<MetricsWindow> windows = new ArrayList<>();
  private Double telemetryLag;
  private boolean unreachable;

  public StubMetricsSource() {
    reset();
  }

  /** Answers both figures of a scope; null means an empty answer. */
  public void answer(ApiScope scope, Double latencyP95Seconds, Double errorRate) {
    latencies.put(scope, latencyP95Seconds);
    errorRates.put(scope, errorRate);
  }

  /** Answers the telemetry lag; null means an empty answer. */
  public void answerTelemetryLag(Double p95Seconds) {
    this.telemetryLag = p95Seconds;
  }

  /** Makes every reading fail as a store that cannot be reached. */
  public void becomeUnreachable() {
    unreachable = true;
  }

  /** Everything empty, reachable again, history cleared. */
  public void reset() {
    latencies.clear();
    errorRates.clear();
    windows.clear();
    telemetryLag = null;
    unreachable = false;
  }

  /** The windows asked for since the last reset, one per reading. */
  public List<MetricsWindow> windowsAsked() {
    return List.copyOf(windows);
  }

  @Override
  public OptionalDouble latencyP95Seconds(ApiScope scope, MetricsWindow window) {
    record(window);
    return answer(latencies.get(scope));
  }

  @Override
  public OptionalDouble serverErrorRate(ApiScope scope, MetricsWindow window) {
    record(window);
    return answer(errorRates.get(scope));
  }

  @Override
  public OptionalDouble telemetryLagP95Seconds(MetricsWindow window) {
    record(window);
    return answer(telemetryLag);
  }

  private void record(MetricsWindow window) {
    windows.add(window);
    if (unreachable) {
      throw new MetricsUnavailableException(UNAVAILABLE);
    }
  }

  private static OptionalDouble answer(Double value) {
    return value == null ? OptionalDouble.empty() : OptionalDouble.of(value);
  }
}
