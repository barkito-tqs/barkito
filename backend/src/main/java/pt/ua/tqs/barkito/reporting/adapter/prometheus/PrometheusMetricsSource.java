package pt.ua.tqs.barkito.reporting.adapter.prometheus;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.OptionalDouble;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;
import pt.ua.tqs.barkito.reporting.models.ApiScope;
import pt.ua.tqs.barkito.reporting.models.MetricsUnavailableException;
import pt.ua.tqs.barkito.reporting.models.MetricsWindow;
import pt.ua.tqs.barkito.reporting.port.MetricsSource;

/**
 * US-32: reads the technical metrics from Prometheus's HTTP query API. Every PromQL query lives in
 * this adapter; the reporting module only sees the {@link MetricsSource} port.
 */
@Component
public class PrometheusMetricsSource implements MetricsSource {

  private static final String QUERY_PATH = "/api/v1/query";
  private static final String QUERY_PARAM = "query";
  private static final String QUERY_TEMPLATE = "{q}";
  private static final String SUCCESS = "success";
  private static final String NAN = "NaN";
  private static final String POSITIVE_INFINITY = "+Inf";
  private static final String UNAVAILABLE =
      "The metrics store cannot be reached. Try again in a moment.";

  private static final String ALL_SELECTOR = "uri=~\"/api/.*\"";
  private static final String FIND_BOATS_SELECTOR =
      "method=\"GET\", uri=\"/api/v1/docks/{dockId}/boats\"";
  private static final String TRIP_LOOP_SELECTOR =
      "method=\"POST\", uri=~\"/api/v1/reservations|/api/v1/trips|/api/v1/trips/current/end\"";

  private final String baseUrl;
  private final RestClient client;

  public PrometheusMetricsSource(
      @Value("${barkito.metrics.prometheus-url}") String baseUrl,
      @Value("${barkito.metrics.timeout}") Duration timeout) {
    this.baseUrl = baseUrl;
    HttpClient httpClient = HttpClient.newBuilder().connectTimeout(timeout).build();
    JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
    factory.setReadTimeout(timeout);
    this.client = RestClient.builder().requestFactory(factory).build();
  }

  @Override
  public OptionalDouble latencyP95Seconds(ApiScope scope, MetricsWindow window) {
    return query(latencyQuery(scope, window));
  }

  @Override
  public OptionalDouble serverErrorRate(ApiScope scope, MetricsWindow window) {
    return query(errorRateQuery(scope, window));
  }

  @Override
  public OptionalDouble telemetryLagP95Seconds(MetricsWindow window) {
    return query(telemetryLagQuery(window));
  }

  private OptionalDouble query(String promql) {
    URI uri =
        UriComponentsBuilder.fromUriString(baseUrl)
            .path(QUERY_PATH)
            .queryParam(QUERY_PARAM, QUERY_TEMPLATE)
            .encode()
            .buildAndExpand(promql)
            .toUri();
    PrometheusResponse response;
    try {
      response = client.get().uri(uri).retrieve().body(PrometheusResponse.class);
    } catch (RestClientException e) {
      throw new MetricsUnavailableException(UNAVAILABLE, e);
    }
    if (response == null || !SUCCESS.equals(response.status()) || response.data() == null) {
      throw new MetricsUnavailableException(UNAVAILABLE);
    }
    List<PrometheusResult> results = response.data().result();
    if (results == null || results.isEmpty()) {
      return OptionalDouble.empty();
    }
    List<Object> value = results.getFirst().value();
    if (value == null || value.size() < 2) {
      return OptionalDouble.empty();
    }
    String raw = String.valueOf(value.get(1));
    if (NAN.equals(raw)) {
      return OptionalDouble.empty();
    }
    if (POSITIVE_INFINITY.equals(raw)) {
      return OptionalDouble.of(Double.POSITIVE_INFINITY);
    }
    try {
      return OptionalDouble.of(Double.parseDouble(raw));
    } catch (NumberFormatException e) {
      throw new MetricsUnavailableException(UNAVAILABLE, e);
    }
  }

  private static String selector(ApiScope scope) {
    return switch (scope) {
      case ALL -> ALL_SELECTOR;
      case FIND_BOATS -> FIND_BOATS_SELECTOR;
      case TRIP_LOOP -> TRIP_LOOP_SELECTOR;
    };
  }

  private static String latencyQuery(ApiScope scope, MetricsWindow window) {
    String selector = selector(scope);
    String range = window.code();
    if (scope == ApiScope.ALL) {
      return "histogram_quantile(0.95, sum by (le) "
          + "(rate(http_server_requests_seconds_bucket{"
          + selector
          + "}["
          + range
          + "])))";
    }
    return "max(histogram_quantile(0.95, sum by (le, uri) "
        + "(rate(http_server_requests_seconds_bucket{"
        + selector
        + "}["
        + range
        + "]))))";
  }

  private static String errorRateQuery(ApiScope scope, MetricsWindow window) {
    String selector = selector(scope);
    String range = window.code();
    if (scope == ApiScope.ALL) {
      return "(sum(rate(http_server_requests_seconds_count{"
          + selector
          + ", outcome=\"SERVER_ERROR\"}["
          + range
          + "])) or vector(0)) / sum(rate(http_server_requests_seconds_count{"
          + selector
          + "}["
          + range
          + "]))";
    }
    String serverErrors =
        "sum by (uri) (rate(http_server_requests_seconds_count{"
            + selector
            + ", outcome=\"SERVER_ERROR\"}["
            + range
            + "]))";
    String allRequests =
        "sum by (uri) (rate(http_server_requests_seconds_count{" + selector + "}[" + range + "]))";
    return "max((" + serverErrors + " or " + allRequests + " * 0) / " + allRequests + ")";
  }

  private static String telemetryLagQuery(MetricsWindow window) {
    return "histogram_quantile(0.95, sum by (le) "
        + "(rate(barkito_telemetry_lag_seconds_bucket["
        + window.code()
        + "])))";
  }

  record PrometheusResponse(String status, PrometheusData data) {}

  record PrometheusData(List<PrometheusResult> result) {}

  record PrometheusResult(List<Object> value) {}
}
