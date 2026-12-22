package pt.ua.tqs.barkito.bdd;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import pt.ua.tqs.barkito.accounts.models.Role;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.repository.BerthRepository;
import pt.ua.tqs.barkito.fleet.repository.BoatRepository;
import pt.ua.tqs.barkito.fleet.repository.DockRepository;
import pt.ua.tqs.barkito.rules.models.RulesOfUse;
import pt.ua.tqs.barkito.trips.models.Trip;
import pt.ua.tqs.barkito.trips.repository.TripRepository;

/** US-29: the past trips of an end user, with their docks and their charges apart. */
public class UserDashboardSteps {

  private static final BigDecimal CENTS_PER_EURO = BigDecimal.valueOf(100);
  private static final LocalDate TODAY = LocalDate.of(2026, 12, 9);

  @Autowired private MockMvc mockMvc;

  @Autowired private DevTokens devTokens;

  @Autowired private ScenarioFleet fleet;

  @Autowired private TestClock clock;

  @Autowired private BoatRepository boats;

  @Autowired private BerthRepository berths;

  @Autowired private DockRepository docks;

  @Autowired private TripRepository trips;

  private final String subject = "bdd-dashboard-user-" + UUID.randomUUID();
  private ResultActions response;

  private static int cents(BigDecimal euros) {
    return euros.multiply(CENTS_PER_EURO).intValueExact();
  }

  private Instant at(String time) {
    return TODAY.atTime(LocalTime.parse(time)).atZone(clock.getZone()).toInstant();
  }

  /** The name the dock was saved with, made unique for the scenario. */
  private String dockName(String dock) {
    return docks.findById(fleet.dock(dock)).orElseThrow().name();
  }

  private UUID aBoat(String code, String type, String dock) {
    return boats.save(Boat.register(code, BoatType.valueOf(type), fleet.dock(dock))).id();
  }

  private Trip aTripStarted(String code, String type, String from, Instant started) {
    return Trip.start(
        subject,
        aBoat(code, type, from),
        BoatType.valueOf(type),
        started,
        RulesOfUse.DEFAULT.maxTripMinutes(),
        1,
        fleet.dock(from));
  }

  @Given(
      "^the user ended a (\\d+)-minute trip on the (STANDARD|XL) boat \"([^\"]*)\" from \"([^\"]*)\""
          + " to \"([^\"]*)\" at (\\d+:\\d+)(?: with a hold fee of ([\\d.]+) €)?$")
  public void theUserEndedATrip(
      int minutes, String type, String code, String from, String to, String endedAt, String hold) {
    Instant ended = at(endedAt);
    Trip trip = aTripStarted(code, type, from, ended.minus(Duration.ofMinutes(minutes)));
    UUID berth = berths.findByDockIdOrderByNumberAsc(fleet.dock(to)).getFirst().id();
    trip.end(berth, ended, hold == null ? 0 : cents(new BigDecimal(hold)));
    trips.save(trip);
  }

  @Given("the user is on a trip on the {word} boat {string} from {string} since {word}")
  public void theUserIsOnATrip(String type, String code, String from, String since) {
    trips.save(aTripStarted(code, type, from, at(since)));
  }

  @When("the user looks at their past trips")
  public void theUserLooksAtTheirPastTrips() throws Exception {
    response =
        mockMvc.perform(
            get("/api/v1/trips")
                .header(HttpHeaders.AUTHORIZATION, devTokens.bearer(Role.END_USER, subject)));
  }

  @Then("the user sees {int} past trip(s)")
  public void theUserSeesPastTrips(int count) throws Exception {
    response.andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(count));
  }

  @Then("past trip {int} went on the boat {string} from {string} to {string}")
  public void thePastTripWent(int position, String code, String from, String to) throws Exception {
    String trip = "$[%d]".formatted(position - 1);
    response
        .andExpect(jsonPath(trip + ".boatCode").value(code))
        .andExpect(jsonPath(trip + ".startDock").value(dockName(from)))
        .andExpect(jsonPath(trip + ".endDock").value(dockName(to)));
  }

  @Then(
      "past trip {int} costs {bigdecimal} € to unlock, {int} minutes for {bigdecimal} €, {int}"
          + " overtime minutes for {bigdecimal} €, a hold fee of {bigdecimal} € and {bigdecimal} €"
          + " in total")
  public void thePastTripCosts(
      int position,
      BigDecimal unlock,
      int minutes,
      BigDecimal minutesPrice,
      int overtimeMinutes,
      BigDecimal overtimePrice,
      BigDecimal holdFee,
      BigDecimal total)
      throws Exception {
    String price = "$[%d].price".formatted(position - 1);
    response
        .andExpect(jsonPath(price + ".unlockCents").value(cents(unlock)))
        .andExpect(jsonPath(price + ".normalMinutes").value(minutes))
        .andExpect(jsonPath(price + ".minutesCents").value(cents(minutesPrice)))
        .andExpect(jsonPath(price + ".overtimeMinutes").value(overtimeMinutes))
        .andExpect(jsonPath(price + ".overtimeCents").value(cents(overtimePrice)))
        .andExpect(jsonPath(price + ".holdFeeCents").value(cents(holdFee)))
        .andExpect(jsonPath(price + ".totalCents").value(cents(total)));
  }
}
