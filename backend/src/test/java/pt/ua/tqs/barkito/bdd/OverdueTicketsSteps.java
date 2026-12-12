package pt.ua.tqs.barkito.bdd;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.cucumber.java.After;
import io.cucumber.java.ParameterType;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.util.UUID;
import org.assertj.core.api.Assertions;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import pt.ua.tqs.barkito.accounts.models.Role;
import pt.ua.tqs.barkito.alerts.models.AlertType;
import pt.ua.tqs.barkito.maintenance.application.OverdueTicketJob;

/**
 * Steps of overdue_tickets.feature (US-24). The tickets are the ones of {@link
 * TechnicianTicketsSteps}; the operator reads them through the API and the alerts from {@link
 * RecordingAlertChannel}.
 */
public class OverdueTicketsSteps {

  private final MockMvc mockMvc;
  private final DevTokens devTokens;
  private final TestClock clock;
  private final OverdueTicketJob overdueJob;
  private final RecordingAlertChannel alerts;
  private final TechnicianTicketsSteps technician;

  public OverdueTicketsSteps(
      MockMvc mockMvc,
      DevTokens devTokens,
      TestClock clock,
      OverdueTicketJob overdueJob,
      RecordingAlertChannel alerts,
      TechnicianTicketsSteps technician) {
    this.mockMvc = mockMvc;
    this.devTokens = devTokens;
    this.clock = clock;
    this.overdueJob = overdueJob;
    this.alerts = alerts;
    this.technician = technician;
  }

  @After
  public void backToTheSystemClock() {
    clock.reset();
  }

  @Given("^it is (\\d{2}:\\d{2}:\\d{2})$")
  public void itIs(String time) {
    clock.set(technician.today(time));
  }

  @When("the SLA deadlines are checked")
  public void theSlaDeadlinesAreChecked() {
    overdueJob.markOverdueTickets();
  }

  @Then("the operator sees the ticket of {string} as overdue: {word}")
  public void theOperatorSeesTheTicketAsOverdue(String code, String overdue) throws Exception {
    mockMvc
        .perform(
            get("/api/v1/tickets")
                .header(HttpHeaders.AUTHORIZATION, devTokens.bearer(Role.OPERATOR)))
        .andExpect(status().isOk())
        .andExpect(
            jsonPath("$[?(@.boatCode == '%s')].overdue".formatted(code))
                .value("yes".equals(overdue)));
  }

  @Then("the operator is alerted that the ticket of {string} missed its {alertedTarget}")
  public void theOperatorIsAlerted(String code, String target) {
    UUID ticket = technician.ticketOf(code).id();
    Assertions.assertThat(alerts.sent())
        .filteredOn(alert -> alert.subjectId().equals(ticket))
        .filteredOn(alert -> alert.message().contains(target))
        .singleElement()
        .satisfies(
            alert -> {
              Assertions.assertThat(alert.type()).isEqualTo(AlertType.TICKET_OVERDUE);
              Assertions.assertThat(alert.message()).contains(code);
            });
  }

  /** US-25: a TOW ticket has the on-site target besides the SLA deadline of every ticket (BR18). */
  @ParameterType("SLA deadline|on-site target")
  public String alertedTarget(String target) {
    return target;
  }

  @Then("the operator is not alerted about the ticket of {string}")
  public void theOperatorIsNotAlerted(String code) {
    UUID ticket = technician.ticketOf(code).id();
    Assertions.assertThat(alerts.sent()).noneMatch(alert -> alert.subjectId().equals(ticket));
  }
}
