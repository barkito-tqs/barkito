package pt.ua.tqs.barkito.bdd;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.JsonPath;
import io.cucumber.datatable.DataTable;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import pt.ua.tqs.barkito.accounts.models.Role;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.repository.BoatRepository;
import pt.ua.tqs.barkito.maintenance.models.Ticket;
import pt.ua.tqs.barkito.maintenance.models.TicketStatus;
import pt.ua.tqs.barkito.maintenance.models.TicketType;
import pt.ua.tqs.barkito.maintenance.repository.TicketRepository;
import pt.ua.tqs.barkito.rules.models.RulesOfUse;
import pt.ua.tqs.barkito.trips.models.Trip;
import pt.ua.tqs.barkito.trips.repository.TripRepository;

/**
 * Steps of client_kpis.feature (US-31). The past trips and tickets are placed straight in the
 * repositories, in a period no other test uses; the client manager reads the KPIs through the API.
 */
public class ClientKpiSteps {

  private static final DateTimeFormatter DATE_TIME =
      DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
  private static final int BATTERY_PERCENT = 80;
  private static final int OPERATING_HOURS_PER_DAY = 14;
  private static final double PRECISION = 1e-6;

  private final MockMvc mockMvc;
  private final DevTokens devTokens;
  private final TestClock clock;
  private final ScenarioFleet fleet;
  private final BoatRepository boats;
  private final TripRepository trips;
  private final TicketRepository tickets;

  private DocumentContext kpis;

  public ClientKpiSteps(
      MockMvc mockMvc,
      DevTokens devTokens,
      TestClock clock,
      ScenarioFleet fleet,
      BoatRepository boats,
      TripRepository trips,
      TicketRepository tickets) {
    this.mockMvc = mockMvc;
    this.devTokens = devTokens;
    this.clock = clock;
    this.fleet = fleet;
    this.boats = boats;
    this.trips = trips;
    this.tickets = tickets;
  }

  @Given("the boat {string} made these trips:")
  public void theBoatMadeTheseTrips(String code, DataTable table) {
    UUID boat = boat(code);
    table
        .asMaps()
        .forEach(
            row -> {
              Trip trip =
                  Trip.start(
                      "kpi-user",
                      boat,
                      BoatType.STANDARD,
                      at(row.get("from")),
                      RulesOfUse.DEFAULT_MAX_TRIP_MINUTES,
                      Trip.MIN_PASSENGERS);
              trip.endOnTheCanal(at(row.get("to")), 0);
              trips.save(trip);
            });
  }

  /** A ticket without a closing time is still open. */
  @Given("the boat {string} had these REPAIR tickets:")
  public void theBoatHadTheseRepairTickets(String code, DataTable table) {
    UUID boat = boat(code);
    table
        .asMaps()
        .forEach(
            row -> {
              String closed = row.get("closed");
              tickets.save(
                  new Ticket(
                      UUID.randomUUID(),
                      boat,
                      TicketType.REPAIR,
                      closed == null ? TicketStatus.OPEN : TicketStatus.CLOSED,
                      null,
                      at(row.get("opened")),
                      at(row.get("due")),
                      null,
                      closed == null ? null : at(closed)));
            });
  }

  @When("^the client manager asks for the KPIs from (\\S+) to (\\S+)$")
  public void theClientManagerAsksForTheKpis(String from, String to) throws Exception {
    String body =
        mockMvc
            .perform(
                get("/api/v1/kpis")
                    .param("from", from)
                    .param("to", to)
                    .header(HttpHeaders.AUTHORIZATION, devTokens.bearer(Role.CLIENT_MANAGER)))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    kpis = JsonPath.parse(body);
  }

  @Then("^the KPIs show (\\d+) trips, (\\d+) on (\\S+) and (\\d+) on (\\S+)$")
  public void theKpisShowTheTrips(int total, int first, String day, int second, String nextDay) {
    assertThat(kpis.<Integer>read("$.total.trips")).isEqualTo(total);
    assertThat(kpis.<List<String>>read("$.tripsPerDay[*].day")).containsExactly(day, nextDay);
    assertThat(kpis.<List<Integer>>read("$.tripsPerDay[*].trips")).containsExactly(first, second);
  }

  /** The fleet is shared by every test, so the share is turned back into the hours on trips. */
  @Then("{double} hours of the operating time of the boats in service were spent on trips")
  public void hoursWereSpentOnTrips(double hours) {
    int days = kpis.<List<String>>read("$.tripsPerDay[*].day").size();
    int boatsInService = kpis.read("$.boatsInService");
    double offered = (double) OPERATING_HOURS_PER_DAY * days * boatsInService;
    assertThat(number("$.total.utilisation") * offered).isCloseTo(hours, within(PRECISION));
  }

  @Then("{int} of the {int} tickets due was closed by its SLA deadline")
  public void ticketsWereClosedInTime(int inTime, int due) {
    assertThat(kpis.<Integer>read("$.total.ticketsClosedInTime")).isEqualTo(inTime);
    assertThat(kpis.<Integer>read("$.total.ticketsDue")).isEqualTo(due);
    assertThat(number("$.total.availability")).isCloseTo((double) inTime / due, within(PRECISION));
  }

  @Then("the average time to repair is {int} hours beside an SLA deadline of {int} hours")
  public void theAverageTimeToRepairIs(int hours, int deadline) {
    assertThat(number("$.total.averageRepairHours")).isCloseTo(hours, within(PRECISION));
    assertThat(number("$.repairDeadlineHours")).isCloseTo(deadline, within(PRECISION));
  }

  private double number(String path) {
    return kpis.<Number>read(path).doubleValue();
  }

  /** The boat of this code, in service, stored the first time the scenario names it. */
  private UUID boat(String code) {
    return boats
        .findByCode(code)
        .orElseGet(
            () ->
                boats.save(
                    Boat.restore(
                        UUID.randomUUID(),
                        code,
                        BoatType.STANDARD,
                        fleet.homeDock(),
                        BoatState.AVAILABLE,
                        new BoatStatus(BATTERY_PERCENT, null, null, true, false, List.of()))))
        .id();
  }

  private Instant at(String dateTime) {
    return LocalDateTime.parse(dateTime, DATE_TIME).atZone(clock.getZone()).toInstant();
  }
}
