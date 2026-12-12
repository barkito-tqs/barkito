package pt.ua.tqs.barkito.bdd;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.assertj.core.api.Assertions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import pt.ua.tqs.barkito.accounts.models.Role;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.repository.BoatRepository;
import pt.ua.tqs.barkito.maintenance.application.SlaService;
import pt.ua.tqs.barkito.maintenance.models.FieldTechnician;
import pt.ua.tqs.barkito.maintenance.models.Ticket;
import pt.ua.tqs.barkito.maintenance.models.TicketStatus;
import pt.ua.tqs.barkito.maintenance.models.TicketType;
import pt.ua.tqs.barkito.maintenance.repository.FieldTechnicianRepository;
import pt.ua.tqs.barkito.maintenance.repository.TicketRepository;
import pt.ua.tqs.barkito.rules.application.RulesService;
import pt.ua.tqs.barkito.telemetry.adapter.simulator.SimulatedTelemetrySource;

/**
 * Steps of technician_tickets.feature (US-22). "I" is the Field Technician whose account is the dev
 * technician token (seeded by the dev profile). Boats and tickets are placed straight in the
 * repositories; telemetry and the technician's requests then go through the running system.
 */
public class TechnicianTicketsSteps {

  /** The idp subject of the seeded technician Tiago: the id of the Keycloak user technician. */
  private static final String MY_SUBJECT = "50d03946-1de4-44a8-b4ca-743cf7594871";

  private static final int LOW_BATTERY_PERCENT = 12;

  /** The day of the scenarios that set the time of day (US-24). */
  static final LocalDate TODAY = LocalDate.of(2026, 12, 1);

  private final MockMvc mockMvc;
  private final DevTokens devTokens;
  private final BoatRepository boats;
  private final TicketRepository tickets;
  private final FieldTechnicianRepository technicians;
  private final SimulatedTelemetrySource telemetry;
  private final ScenarioFleet fleet;
  private final TestClock clock;

  @Autowired private RulesService rulesOfUse;

  @Autowired private SlaService slaDeadlines;

  /** The ticket each scenario gave each boat; a boat may get more tickets later. */
  private final Map<String, UUID> ticketOfBoat = new HashMap<>();

  private ResultActions response;

  public TechnicianTicketsSteps(
      MockMvc mockMvc,
      DevTokens devTokens,
      BoatRepository boats,
      TicketRepository tickets,
      FieldTechnicianRepository technicians,
      SimulatedTelemetrySource telemetry,
      ScenarioFleet fleet,
      TestClock clock) {
    this.mockMvc = mockMvc;
    this.devTokens = devTokens;
    this.boats = boats;
    this.tickets = tickets;
    this.technicians = technicians;
    this.telemetry = telemetry;
    this.fleet = fleet;
    this.clock = clock;
  }

  @Given("I have a {word} ticket for the boat {string} due in {int} hour(s)")
  public void iHaveATicket(String type, String code, int hours) {
    FieldTechnician me = technicians.findByIdpSubject(MY_SUBJECT).orElseThrow();
    openTicket(me, TicketType.valueOf(type), code, hours);
  }

  /** US-24: a ticket opened today at that time, with the SLA deadline of its type (BR18). */
  @Given("I have a {word} ticket for the boat {string} opened at {string}")
  public void iHaveATicketOpenedAt(String type, String code, String time) {
    FieldTechnician me = technicians.findByIdpSubject(MY_SUBJECT).orElseThrow();
    TicketType ticketType = TicketType.valueOf(type);
    Boat boat = waitingBoat(ticketType, code);
    Ticket ticket =
        tickets.save(
            Ticket.open(
                boat.id(),
                ticketType,
                me.id(),
                today(time),
                slaDeadlines.policyFor(ticketType),
                rulesOfUse.current().operatingHours(),
                clock.getZone()));
    ticketOfBoat.put(code, ticket.id());
  }

  @Given(
      "the Field Technician {string} has a {word} ticket for the boat {string} due in {int} hour(s)")
  public void anotherTechnicianHasATicket(String name, String type, String code, int hours) {
    FieldTechnician technician =
        technicians.findAll().stream().filter(t -> t.name().equals(name)).findFirst().orElseThrow();
    openTicket(technician, TicketType.valueOf(type), code, hours);
  }

  @Given("telemetry shows the boat {string} at {int} % battery, plugged in: {word}")
  public void telemetryShowsTheBoat(String code, int battery, String pluggedIn) {
    telemetry.publish(
        ContractTelemetry.atDock(code, battery, "yes".equals(pluggedIn), fleet.homeDock(), null));
  }

  @Given("the boat {string} still reports the fault {string}")
  public void theBoatStillReportsAFault(String code, String fault) {
    telemetry.publish(
        ContractTelemetry.atDock(code, LOW_BATTERY_PERCENT, true, fleet.homeDock(), fault));
  }

  @When("I open my tickets")
  public void iOpenMyTickets() throws Exception {
    response = mockMvc.perform(asMe(get("/api/v1/technician/tickets")));
  }

  @When("I add the note {string} to the ticket of {string}")
  public void iAddANote(String text, String code) throws Exception {
    response =
        mockMvc.perform(
            asMe(post("/api/v1/technician/tickets/{id}/notes", ticketOf(code).id()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\": \"%s\"}".formatted(text)));
  }

  @When("I close the ticket of {string}")
  public void iCloseTheTicket(String code) throws Exception {
    response =
        mockMvc.perform(asMe(post("/api/v1/technician/tickets/{id}/closure", ticketOf(code).id())));
  }

  /** US-25: I arrived on site for a TOW ticket. */
  @When("I record my arrival on site for the ticket of {string}")
  public void iRecordMyArrival(String code) throws Exception {
    response =
        mockMvc.perform(asMe(post("/api/v1/technician/tickets/{id}/arrival", ticketOf(code).id())));
  }

  /** US-23: the operator hands the ticket to me, through the operator's endpoint. */
  @When("the operator reassigns the ticket of {string} to me")
  public void theOperatorReassignsTheTicketToMe(String code) throws Exception {
    FieldTechnician me = technicians.findByIdpSubject(MY_SUBJECT).orElseThrow();
    mockMvc
        .perform(
            put("/api/v1/tickets/{id}/technician", ticketOf(code).id())
                .header(HttpHeaders.AUTHORIZATION, devTokens.bearer(Role.OPERATOR))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"technicianId\": \"%s\"}".formatted(me.id())))
        .andExpect(status().isOk());
  }

  @Then("I see the ticket of {string}")
  public void iSeeTheTicket(String code) throws Exception {
    Assertions.assertThat(boatCodes()).contains(code);
  }

  @Then("I see the ticket of {string} before the ticket of {string}")
  public void iSeeTheTicketBefore(String first, String second) throws Exception {
    List<String> codes = boatCodes();
    Assertions.assertThat(codes).contains(first, second);
    Assertions.assertThat(codes.indexOf(first)).isLessThan(codes.indexOf(second));
  }

  @Then("I do not see the ticket of {string}")
  public void iDoNotSeeTheTicket(String code) throws Exception {
    Assertions.assertThat(boatCodes()).doesNotContain(code);
  }

  @Then("the ticket of {string} is open with the note {string}")
  public void theTicketIsOpenWithTheNote(String code, String text) throws Exception {
    String ticket = "$[?(@.boatCode == '%s')]".formatted(code);
    mockMvc
        .perform(asMe(get("/api/v1/technician/tickets")))
        .andExpect(status().isOk())
        .andExpect(jsonPath(ticket + ".status").value("OPEN"))
        .andExpect(jsonPath(ticket + ".notes[0].text").value(text));
  }

  @Then("the ticket of {string} is closed with its closing time")
  public void theTicketIsClosed(String code) throws Exception {
    response.andExpect(status().isOk());
    Ticket ticket = ticketOf(code);
    Assertions.assertThat(ticket.status()).isEqualTo(TicketStatus.CLOSED);
    Assertions.assertThat(ticket.closedAt()).isNotNull();
  }

  @Then("the ticket of {string} is still open")
  public void theTicketIsStillOpen(String code) {
    Assertions.assertThat(ticketOf(code).isOpen()).isTrue();
  }

  @Then("an open {word} ticket is opened for the boat {string}")
  public void anOpenTicketIsOpened(String type, String code) {
    UUID boatId = boats.findByCode(code).orElseThrow().id();
    Assertions.assertThat(tickets.findAll())
        .anyMatch(
            t -> t.boatId().equals(boatId) && t.isOpen() && t.type() == TicketType.valueOf(type));
  }

  @Then("my request is refused with the status {int}")
  public void myRequestIsRefused(int status) throws Exception {
    response.andExpect(status().is(status));
  }

  private void openTicket(FieldTechnician technician, TicketType type, String code, int hours) {
    Boat boat = waitingBoat(type, code);
    Instant now = Instant.now();
    Ticket ticket =
        tickets.save(
            new Ticket(
                UUID.randomUUID(),
                boat.id(),
                type,
                TicketStatus.OPEN,
                technician.id(),
                now.minus(Duration.ofHours(1)),
                now.plus(Duration.ofHours(hours)),
                null,
                null));
    ticketOfBoat.put(code, ticket.id());
  }

  /** A boat in the state that waits for a ticket of this type. */
  private Boat waitingBoat(TicketType type, String code) {
    BoatState waiting =
        switch (type) {
          case CHARGE -> BoatState.CHARGE_REQUIRED;
          case TOW -> BoatState.TOW_REQUIRED;
          case RETURN -> BoatState.RETURN_REQUIRED;
          case REPAIR -> BoatState.REPAIR_REQUIRED;
        };
    BoatStatus reading = new BoatStatus(LOW_BATTERY_PERCENT, null, null, true, false, List.of());
    return boats.save(
        Boat.restore(
            UUID.randomUUID(), code, BoatType.STANDARD, fleet.homeDock(), waiting, reading));
  }

  /** Today at a time of day such as "10:00" or "12:00:01", in the scenarios' zone. */
  Instant today(String time) {
    return TODAY.atTime(LocalTime.parse(time)).atZone(clock.getZone()).toInstant();
  }

  Ticket ticketOf(String code) {
    return tickets.findById(ticketOfBoat.get(code)).orElseThrow();
  }

  private List<String> boatCodes() throws Exception {
    String body =
        response.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    return JsonPath.read(body, "$[*].boatCode");
  }

  private MockHttpServletRequestBuilder asMe(MockHttpServletRequestBuilder request) {
    return request.header(HttpHeaders.AUTHORIZATION, devTokens.bearer(Role.TECHNICIAN, MY_SUBJECT));
  }
}
