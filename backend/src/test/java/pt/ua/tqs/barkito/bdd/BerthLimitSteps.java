package pt.ua.tqs.barkito.bdd;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.cucumber.java.en.When;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import pt.ua.tqs.barkito.accounts.models.Role;

/** Steps of US-27: the client manager sets the berth limits through the API. */
public class BerthLimitSteps {

  private final MockMvc mockMvc;
  private final DevTokens devTokens;
  private final ScenarioFleet fleet;

  public BerthLimitSteps(MockMvc mockMvc, DevTokens devTokens, ScenarioFleet fleet) {
    this.mockMvc = mockMvc;
    this.devTokens = devTokens;
    this.fleet = fleet;
  }

  @When("the client manager sets the berth limit of the dock {string} to {int}")
  public void theClientManagerSetsTheBerthLimit(String dock, int limit) throws Exception {
    mockMvc
        .perform(
            put("/api/v1/docks/{id}/berth-limit", fleet.dock(dock))
                .header(HttpHeaders.AUTHORIZATION, devTokens.bearer(Role.CLIENT_MANAGER))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"limit\": %d}".formatted(limit)))
        .andExpect(status().isOk());
  }
}
