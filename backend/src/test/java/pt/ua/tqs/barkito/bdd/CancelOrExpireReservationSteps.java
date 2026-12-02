package pt.ua.tqs.barkito.bdd;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import pt.ua.tqs.barkito.accounts.models.Role;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.repository.BoatRepository;

/**
 * Steps of cancel_or_expire_reservation.feature (US-11). The end user is the one of {@link
 * ReserveBoatSteps}; time passes by moving the scenario clock, and the API expires a due
 * reservation before answering, so no step waits for the expiry job.
 */
public class CancelOrExpireReservationSteps {

  private static final String URL = "/api/v1/reservations";

  @Autowired private MockMvc mockMvc;

  @Autowired private DevTokens devTokens;

  @Autowired private TestClock clock;

  @Autowired private ScenarioFleet fleet;

  @Autowired private BoatRepository boats;

  @Autowired private BoatService boatService;

  @Autowired private ReserveBoatSteps reservation;

  private MockHttpServletRequestBuilder asTheUser(MockHttpServletRequestBuilder request) {
    return request.header(
        HttpHeaders.AUTHORIZATION, devTokens.bearer(Role.END_USER, reservation.customer()));
  }

  private static Duration minutesAndSeconds(int minutes, int seconds) {
    return Duration.ofMinutes(minutes).plusSeconds(seconds);
  }

  @Given("^(\\d+):(\\d{2}) have passed$")
  public void timeHasPassed(int minutes, int seconds) {
    clock.set(clock.instant().plus(minutesAndSeconds(minutes, seconds)));
  }

  @When("^the user cancels the reservation after (\\d+):(\\d{2})$")
  public void theUserCancelsAfter(int minutes, int seconds) throws Exception {
    String current =
        mockMvc
            .perform(asTheUser(get(URL + "/current")))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    String id = JsonPath.read(current, "$.id");
    timeHasPassed(minutes, seconds);
    mockMvc.perform(asTheUser(post(URL + "/" + id + "/cancel"))).andExpect(status().isOk());
  }

  /** Telemetry finds the boat by its code, so the boat must have a code no other scenario uses. */
  @When("the boat {string} reports a fault")
  public void theBoatReportsAFault(String code) {
    BoatStatus now = boats.findById(fleet.boat(code)).orElseThrow().status().orElseThrow();
    BoatStatus faulty =
        new BoatStatus(
            now.batteryPercent(),
            now.berthId(),
            now.position(),
            now.locked(),
            now.pluggedIn(),
            List.of("MOTOR_OVERHEAT"));
    boatService.recordStatus(code, faulty);
  }

  @Then("^the reservation is (CANCELLED|EXPIRED) with a hold fee of (\\d+\\.\\d{2}) €$")
  public void theReservationEndedWithAFeeOf(String state, BigDecimal euros) throws Exception {
    int cents = euros.movePointRight(2).intValueExact();
    mockMvc
        .perform(asTheUser(get(URL + "/latest")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value(state))
        .andExpect(jsonPath("$.holdFeeCents").value(cents));
  }

  @Then("the user still has an active reservation")
  public void theUserStillHasAnActiveReservation() throws Exception {
    mockMvc
        .perform(asTheUser(get(URL + "/current")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("ACTIVE"));
  }
}
