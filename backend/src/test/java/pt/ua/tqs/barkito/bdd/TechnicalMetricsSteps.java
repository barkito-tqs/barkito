package pt.ua.tqs.barkito.bdd;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.JsonPath;
import io.cucumber.datatable.DataTable;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import pt.ua.tqs.barkito.accounts.models.Role;
import pt.ua.tqs.barkito.reporting.StubMetricsSource;
import pt.ua.tqs.barkito.reporting.models.ApiScope;

/**
 * Steps of technical_metrics.feature (US-32). The metrics store is a stub the scenario fills; the
 * client manager reads the technical metrics through the API.
 */
public class TechnicalMetricsSteps {

  private static final double PRECISION = 1e-6;
  private static final double MILLIS_PER_SECOND = 1000.0;
  private static final double PERCENT = 100.0;

  private final MockMvc mockMvc;
  private final DevTokens devTokens;
  private final StubMetricsSource metrics;

  private int status;
  private DocumentContext body;

  public TechnicalMetricsSteps(MockMvc mockMvc, DevTokens devTokens, StubMetricsSource metrics) {
    this.mockMvc = mockMvc;
    this.devTokens = devTokens;
    this.metrics = metrics;
  }

  @Given("the metrics store measured over the last 24 hours:")
  public void theMetricsStoreMeasured(DataTable table) {
    metrics.reset();
    Map<String, String> readings =
        table.asMaps().stream()
            .collect(Collectors.toMap(row -> row.get("metric"), row -> row.get("value")));
    metrics.answer(
        ApiScope.ALL,
        secondsOrRatio(readings.get("API latency p95")),
        secondsOrRatio(readings.get("API error rate")));
    metrics.answer(ApiScope.FIND_BOATS, secondsOrRatio(readings.get("finding boats p95")), 0.0);
    metrics.answer(
        ApiScope.TRIP_LOOP,
        secondsOrRatio(readings.get("trip loop latency p95")),
        secondsOrRatio(readings.get("trip loop error rate")));
    metrics.answerTelemetryLag(secondsOrRatio(readings.get("telemetry lag p95")));
  }

  @Given("the metrics store cannot be reached")
  public void theMetricsStoreCannotBeReached() {
    metrics.reset();
    metrics.becomeUnreachable();
  }

  @When("the client manager asks for the technical metrics of the last 24 hours")
  public void theClientManagerAsksForTheTechnicalMetrics() throws Exception {
    MvcResult result =
        mockMvc
            .perform(
                get("/api/v1/technical-metrics")
                    .param("window", "24h")
                    .header(HttpHeaders.AUTHORIZATION, devTokens.bearer(Role.CLIENT_MANAGER)))
            .andReturn();
    status = result.getResponse().getStatus();
    body = JsonPath.parse(result.getResponse().getContentAsString());
  }

  @Then("finding boats meets its SLO with {int} ms")
  public void findingBoatsMeetsItsSlo(int ms) {
    assertThat(status).isEqualTo(200);
    assertThat(number("$.findBoatsLatencyP95Ms.value")).isCloseTo(ms, within(PRECISION));
    assertThat(body.<Boolean>read("$.findBoatsLatencyP95Ms.met")).isTrue();
  }

  @Then("the trip loop latency breaks its SLO with {int} ms")
  public void tripLoopLatencyBreaksItsSlo(int ms) {
    assertThat(status).isEqualTo(200);
    assertThat(number("$.tripLoopLatencyP95Ms.value")).isCloseTo(ms, within(PRECISION));
    assertThat(body.<Boolean>read("$.tripLoopLatencyP95Ms.met")).isFalse();
  }

  @Then("the trip loop error rate meets its SLO with {double} %")
  public void tripLoopErrorRateMeetsItsSlo(double percent) {
    assertThat(status).isEqualTo(200);
    assertThat(number("$.tripLoopErrorRate.value")).isCloseTo(percent / PERCENT, within(PRECISION));
    assertThat(body.<Boolean>read("$.tripLoopErrorRate.met")).isTrue();
  }

  @Then("the telemetry lag meets its SLO with {int} ms")
  public void telemetryLagMeetsItsSlo(int ms) {
    assertThat(status).isEqualTo(200);
    assertThat(number("$.telemetryLagP95Ms.value")).isCloseTo(ms, within(PRECISION));
    assertThat(body.<Boolean>read("$.telemetryLagP95Ms.met")).isTrue();
  }

  @Then("the client manager is told that the metrics store cannot be reached")
  public void theClientManagerIsToldThatTheMetricsStoreCannotBeReached() {
    assertThat(status).isEqualTo(503);
    assertThat(body.<String>read("$.detail"))
        .isEqualTo("The metrics store cannot be reached. Try again in a moment.");
  }

  private double number(String path) {
    return body.<Number>read(path).doubleValue();
  }

  /** A reading is in ms, s or %: the store has seconds and ratios. */
  private static double secondsOrRatio(String reading) {
    String[] parts = reading.trim().split("\\s+");
    double value = Double.parseDouble(parts[0]);
    return switch (parts[1]) {
      case "ms" -> value / MILLIS_PER_SECOND;
      case "s" -> value;
      case "%" -> value / PERCENT;
      default -> throw new IllegalArgumentException("Unknown reading unit: " + parts[1]);
    };
  }
}
