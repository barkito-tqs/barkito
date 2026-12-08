package pt.ua.tqs.barkito.bdd;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.cucumber.java.After;
import io.cucumber.java.en.Given;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import pt.ua.tqs.barkito.accounts.models.Role;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.rules.application.RulesService;
import pt.ua.tqs.barkito.rules.models.RulesOfUse;

/** Steps of US-26: the client manager sets the rules of use through the API. */
public class RulesOfUseSteps {

  private final MockMvc mockMvc;
  private final DevTokens devTokens;
  private final RulesService rulesService;

  public RulesOfUseSteps(MockMvc mockMvc, DevTokens devTokens, RulesService rulesService) {
    this.mockMvc = mockMvc;
    this.devTokens = devTokens;
    this.rulesService = rulesService;
  }

  /** The next scenario starts from the city's rules. */
  @After
  public void backToTheDefaults() {
    rulesService.change(RulesOfUse.DEFAULT);
  }

  @Given("^the client manager sets the operating hours to (\\d{2}:\\d{2})–(\\d{2}:\\d{2})$")
  public void theClientManagerSetsTheOperatingHours(String opensAt, String closesAt)
      throws Exception {
    RulesOfUse defaults = RulesOfUse.DEFAULT;
    String body =
        """
        {"maxTripMinutes": %d, "opensAt": "%s", "closesAt": "%s",
         "minDriverAge": {"STANDARD": %d, "XL": %d}}
        """
            .formatted(
                defaults.maxTripMinutes(),
                opensAt,
                closesAt,
                defaults.minDriverAge(BoatType.STANDARD),
                defaults.minDriverAge(BoatType.XL));
    mockMvc
        .perform(
            put("/api/v1/rules-of-use")
                .header(HttpHeaders.AUTHORIZATION, devTokens.bearer(Role.CLIENT_MANAGER))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isOk());
  }
}
