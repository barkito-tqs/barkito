package pt.ua.tqs.barkito.bdd;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.cucumber.java.After;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.assertj.core.api.Assertions;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import pt.ua.tqs.barkito.accounts.models.Role;
import pt.ua.tqs.barkito.fleet.repository.BoatRepository;
import pt.ua.tqs.barkito.maintenance.application.SlaService;
import pt.ua.tqs.barkito.maintenance.models.SlaDeadlines;
import pt.ua.tqs.barkito.maintenance.models.TicketType;

/** Steps of US-28: the client manager sets the SLA deadlines through the API. */
public class SlaDeadlineSteps {

  private static final int MINUTES_PER_HOUR = 60;

  private final MockMvc mockMvc;
  private final DevTokens devTokens;
  private final SlaService slaService;
  private final BoatRepository boats;
  private final TestClock clock;

  public SlaDeadlineSteps(
      MockMvc mockMvc,
      DevTokens devTokens,
      SlaService slaService,
      BoatRepository boats,
      TestClock clock) {
    this.mockMvc = mockMvc;
    this.devTokens = devTokens;
    this.slaService = slaService;
    this.boats = boats;
    this.clock = clock;
  }

  /** The next scenario starts from the BR18 defaults. */
  @After
  public void backToTheDefaults() {
    slaService.change(SlaDeadlines.DEFAULT);
  }

  @When("the client manager sets the {word} SLA deadline to {int} hour(s)")
  public void theClientManagerSetsTheSlaDeadline(String type, int hours) throws Exception {
    StringBuilder minutes = new StringBuilder();
    for (TicketType ticketType : TicketType.values()) {
      long deadline =
          ticketType == TicketType.valueOf(type)
              ? (long) hours * MINUTES_PER_HOUR
              : SlaDeadlines.DEFAULT.deadline(ticketType).toMinutes();
      minutes
          .append(minutes.isEmpty() ? "" : ", ")
          .append('"')
          .append(ticketType)
          .append("\": ")
          .append(deadline);
    }
    mockMvc
        .perform(
            put("/api/v1/sla-deadlines")
                .header(HttpHeaders.AUTHORIZATION, devTokens.bearer(Role.CLIENT_MANAGER))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"deadlineMinutes\": {" + minutes + "}}"))
        .andExpect(status().isOk());
  }

  /** The day is the scenario's ("today" or "tomorrow"), in the clock's zone. */
  @Then("the ticket of the boat {string} is due {word} at {string}")
  public void theTicketIsDue(String code, String day, String time) throws Exception {
    String body =
        mockMvc
            .perform(
                get("/api/v1/tickets")
                    .header(HttpHeaders.AUTHORIZATION, devTokens.bearer(Role.OPERATOR)))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    String boatId = boats.findByCode(code).orElseThrow().id().toString();
    List<String> dueAt = JsonPath.read(body, "$[?(@.boatId == '%s')].dueAt".formatted(boatId));
    LocalDate today = LocalDate.ofInstant(clock.instant(), clock.getZone());
    LocalDate date = "tomorrow".equals(day) ? today.plusDays(1) : today;
    Instant expected = date.atTime(LocalTime.parse(time)).atZone(clock.getZone()).toInstant();
    Assertions.assertThat(dueAt).containsExactly(expected.toString());
  }
}
