package pt.ua.tqs.barkito.bdd;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.assertj.core.api.Assertions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import pt.ua.tqs.barkito.accounts.models.Role;

/**
 * Steps of assign_technicians_to_docks.feature (US-39). The docks and technicians come from the
 * steps of open_tickets.feature; the operator moves technicians through the API.
 */
public class AssignTechniciansSteps {

  @Autowired private MockMvc mockMvc;
  @Autowired private DevTokens devTokens;
  @Autowired private ScenarioFleet fleet;

  private MvcResult lastResult;

  @When("the operator puts {string} in charge of the dock {string}")
  public void theOperatorPutsInCharge(String technician, String dock) throws Exception {
    lastResult =
        mockMvc
            .perform(
                put("/api/v1/technicians/{id}/dock", idOf(technician))
                    .header(HttpHeaders.AUTHORIZATION, devTokens.bearer(Role.OPERATOR))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"dockId\":\"%s\"}".formatted(fleet.dock(dock))))
            .andReturn();
  }

  @Then("the assignment is refused with the status {int}")
  public void theAssignmentIsRefused(int status) {
    Assertions.assertThat(lastResult.getResponse().getStatus()).isEqualTo(status);
  }

  @Then("the operator sees {string} in charge of the dock {string}")
  public void theOperatorSeesInCharge(String technician, String dock) throws Exception {
    mockMvc
        .perform(
            get("/api/v1/technicians")
                .header(HttpHeaders.AUTHORIZATION, devTokens.bearer(Role.OPERATOR)))
        .andExpect(status().isOk())
        .andExpect(
            jsonPath("$[?(@.id == '%s')].assignedDockId".formatted(idOf(technician)))
                .value(fleet.dock(dock).toString()));
  }

  /** The same id the steps of open_tickets.feature give the technician. */
  private static UUID idOf(String name) {
    return UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
  }
}
