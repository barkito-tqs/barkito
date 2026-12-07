package pt.ua.tqs.barkito.bdd;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import pt.ua.tqs.barkito.accounts.models.Role;
import pt.ua.tqs.barkito.fleet.models.Berth;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.models.TestDocks;
import pt.ua.tqs.barkito.fleet.repository.BerthRepository;
import pt.ua.tqs.barkito.fleet.repository.BoatRepository;
import pt.ua.tqs.barkito.fleet.repository.DockRepository;
import pt.ua.tqs.barkito.telemetry.adapter.simulator.SimulatedTelemetrySource;

public class ActivateBoatSteps {

  private static final int BATTERY_PERCENT = 80;

  private final MockMvc mockMvc;
  private final DevTokens devTokens;
  private final BoatRepository boats;
  private final SimulatedTelemetrySource telemetry;
  private final ScenarioFleet fleet;
  private final DockRepository docks;
  private final BerthRepository berths;

  private ResultActions response;
  private UUID chosenBerth;

  public ActivateBoatSteps(
      MockMvc mockMvc,
      DevTokens devTokens,
      BoatRepository boats,
      SimulatedTelemetrySource telemetry,
      ScenarioFleet fleet,
      DockRepository docks,
      BerthRepository berths) {
    this.mockMvc = mockMvc;
    this.devTokens = devTokens;
    this.boats = boats;
    this.telemetry = telemetry;
    this.fleet = fleet;
    this.docks = docks;
    this.berths = berths;
  }

  @Given("telemetry reports the boat {string} at its dock and plugged in with {int} % battery")
  public void telemetryReportsTheBoatAtItsDockAndPluggedIn(String code, int battery) {
    telemetry.publish(ContractTelemetry.atDock(code, battery, true, fleet.homeDock(), null));
  }

  @Given("telemetry reports the boat {string} at its dock but not plugged in")
  public void telemetryReportsTheBoatAtItsDockButNotPluggedIn(String code) {
    telemetry.publish(
        ContractTelemetry.atDock(code, BATTERY_PERCENT, false, fleet.homeDock(), null));
  }

  @Given("telemetry reports the boat {string} on the canal, away from every dock")
  public void telemetryReportsTheBoatOnTheCanal(String code) {
    telemetry.publish(ContractTelemetry.onTheCanal(code, BATTERY_PERCENT));
  }

  @When("the operator activates the boat {string}")
  public void theOperatorActivatesTheBoat(String code) throws Exception {
    activate(code, aBerthOf(fleet.homeDock(), true));
  }

  @When("the operator activates the boat {string} in a berth of another dock")
  public void theOperatorActivatesTheBoatInABerthOfAnotherDock(String code) throws Exception {
    activate(code, aBerthOf(docks.save(TestDocks.uniqueDock("Elsewhere")).id(), true));
  }

  @When("the operator activates the boat {string} in a berth out of service")
  public void theOperatorActivatesTheBoatInABerthOutOfService(String code) throws Exception {
    activate(code, aBerthOf(fleet.homeDock(), false));
  }

  @When("the operator activates the boat {string} in a berth another boat is moored in")
  public void theOperatorActivatesTheBoatInATakenBerth(String code) throws Exception {
    Berth berth = aBerthOf(fleet.homeDock(), true);
    Boat other =
        Boat.restore(
            UUID.randomUUID(),
            "M-" + UUID.randomUUID().toString().substring(0, 8),
            BoatType.STANDARD,
            fleet.homeDock(),
            BoatState.IN_USE,
            new BoatStatus(BATTERY_PERCENT, fleet.homeDock(), null, true, true, List.of()));
    other.endTrip(berth.id(), false);
    boats.save(other);
    activate(code, berth);
  }

  @Then("the boat {string} is moored in the berth the operator chose")
  public void theBoatIsMooredInTheChosenBerth(String code) {
    assertThat(boats.findByCode(code).orElseThrow().berthId()).contains(chosenBerth);
  }

  private Berth aBerthOf(UUID dock, boolean inService) {
    int number = berths.findByDockIdOrderByNumberAsc(dock).size() + 1;
    return berths.save(new Berth(UUID.randomUUID(), dock, number, inService));
  }

  private void activate(String code, Berth berth) throws Exception {
    chosenBerth = berth.id();
    response =
        mockMvc.perform(
            post("/api/v1/boats/{id}/activation", idOf(code))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"berthId\":\"%s\"}".formatted(berth.id()))
                .header(HttpHeaders.AUTHORIZATION, devTokens.bearer(Role.OPERATOR)));
  }

  @When("the operator deactivates the boat {string}")
  public void theOperatorDeactivatesTheBoat(String code) throws Exception {
    response =
        mockMvc.perform(
            post("/api/v1/boats/{id}/deactivation", idOf(code))
                .header(HttpHeaders.AUTHORIZATION, devTokens.bearer(Role.OPERATOR)));
  }

  /** US-06: retires the boat for good, for the reason given. */
  @When("the operator retires the boat {string} as {word}")
  public void theOperatorRetiresTheBoat(String code, String reason) throws Exception {
    response =
        mockMvc.perform(
            post("/api/v1/boats/{id}/retirement", idOf(code))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"%s\"}".formatted(reason))
                .header(HttpHeaders.AUTHORIZATION, devTokens.bearer(Role.OPERATOR)));
  }

  @When("the operator activates a boat that does not exist")
  public void theOperatorActivatesABoatThatDoesNotExist() throws Exception {
    response =
        mockMvc.perform(
            post("/api/v1/boats/{id}/activation", UUID.randomUUID())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"berthId\":\"%s\"}".formatted(UUID.randomUUID()))
                .header(HttpHeaders.AUTHORIZATION, devTokens.bearer(Role.OPERATOR)));
  }

  @Then("the operator's request is refused with the status {int}")
  public void theOperatorsRequestIsRefused(int status) throws Exception {
    response.andExpect(status().is(status));
  }

  private UUID idOf(String code) {
    return boats.findByCode(code).orElseThrow().id();
  }
}
