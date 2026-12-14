package pt.ua.tqs.barkito.bdd;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.cucumber.java.After;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import pt.ua.tqs.barkito.accounts.application.CustomerService;
import pt.ua.tqs.barkito.accounts.models.Role;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.models.Berth;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.models.Dock;
import pt.ua.tqs.barkito.fleet.models.Position;
import pt.ua.tqs.barkito.fleet.models.ProblemCategory;
import pt.ua.tqs.barkito.fleet.models.TestDocks;
import pt.ua.tqs.barkito.fleet.repository.BerthRepository;
import pt.ua.tqs.barkito.fleet.repository.BoatRepository;
import pt.ua.tqs.barkito.fleet.repository.DockRepository;
import pt.ua.tqs.barkito.maintenance.models.ReportedProblem;
import pt.ua.tqs.barkito.maintenance.models.Ticket;
import pt.ua.tqs.barkito.maintenance.models.TicketStatus;
import pt.ua.tqs.barkito.maintenance.models.TicketType;
import pt.ua.tqs.barkito.maintenance.repository.TicketRepository;
import pt.ua.tqs.barkito.payments.application.DepositService;
import pt.ua.tqs.barkito.payments.models.Payment;
import pt.ua.tqs.barkito.payments.models.PaymentKind;
import pt.ua.tqs.barkito.payments.repository.PaymentRepository;
import pt.ua.tqs.barkito.rules.models.RulesOfUse;
import pt.ua.tqs.barkito.trips.adapter.simulator.SimulatedBoatControl;
import pt.ua.tqs.barkito.trips.models.Trip;
import pt.ua.tqs.barkito.trips.models.TripStatus;
import pt.ua.tqs.barkito.trips.repository.TripRepository;

/**
 * Steps of end_trip_at_dock.feature (US-13). Trips are stored straight in the repository with their
 * deposit held, because unlocking (US-12) is what starts them in the running system. Telemetry goes
 * through {@link BoatService#recordStatus}, as the simulator's readings do.
 */
public class EndTripSteps {

  private static final int FULL_BATTERY = 100;
  private static final BigDecimal CENTS_PER_EURO = BigDecimal.valueOf(100);
  private static final LocalDate TODAY = LocalDate.of(2026, 11, 30);
  private static final YearMonth CARD_EXPIRY = YearMonth.of(2034, 12);
  private static final String ACCEPTING_CARD = "pm_fake_accept";

  @Autowired private MockMvc mockMvc;

  @Autowired private DevTokens devTokens;

  @Autowired private DockRepository docks;

  @Autowired private BerthRepository berths;

  @Autowired private BoatRepository boats;

  @Autowired private BoatService boatService;

  @Autowired private TripRepository trips;

  @Autowired private CustomerService customers;

  @Autowired private DepositService deposits;

  @Autowired private PaymentRepository payments;

  @Autowired private SimulatedBoatControl boatControl;

  @Autowired private TestClock clock;

  @Autowired private ScenarioFleet fleet;

  @Autowired private TicketRepository tickets;

  private final String subject = "bdd-end-trip-user-" + UUID.randomUUID();
  private final Map<String, UUID> berthIds = new HashMap<>();
  private Trip trip;
  private ResultActions response;

  @After
  public void resetTheClock() {
    clock.reset();
  }

  private void setTime(LocalTime time) {
    clock.set(TODAY.atTime(time).atZone(clock.getZone()).toInstant());
  }

  private static int cents(BigDecimal euros) {
    return euros.multiply(CENTS_PER_EURO).intValueExact();
  }

  private String bearer() {
    return devTokens.bearer(Role.END_USER, subject);
  }

  @Given("the dock {string} has {int} berth(s) in service and {int} out of service")
  public void theDockHasBerths(String name, int inService, int outOfService) {
    addBerths(name, docks.save(TestDocks.uniqueDock(name)), inService, outOfService);
  }

  private void addBerths(String name, Dock dock, int inService, int outOfService) {
    fleet.dock(name, dock.id());
    for (int number = 1; number <= inService + outOfService; number++) {
      Berth berth =
          berths.save(new Berth(UUID.randomUUID(), dock.id(), number, number <= inService));
      berthIds.put(name + "#" + number, berth.id());
    }
  }

  @Given(
      "the dock {string} at {double}, {double} has {int} berths in service and {int} out of service")
  public void theDockAtHasBerths(
      String name, double latitude, double longitude, int inService, int outOfService) {
    Dock dock =
        docks.save(
            new Dock(
                UUID.randomUUID(),
                name + " #" + UUID.randomUUID().toString().substring(0, 8),
                null,
                new Position(latitude, longitude),
                inService + outOfService));
    addBerths(name, dock, inService, outOfService);
  }

  @Given(
      "the AVAILABLE boat {string} is moored in berth {int} of the dock {string} with {int} % battery")
  public void theAvailableBoatIsMoored(String code, int number, String dock, int battery) {
    BoatStatus atTheDock = new BoatStatus(battery, fleet.dock(dock), null, true, false, List.of());
    Boat boat =
        Boat.restore(
            UUID.randomUUID(),
            code,
            BoatType.STANDARD,
            fleet.dock(dock),
            BoatState.IN_USE,
            atTheDock);
    boat.endTrip(berthIds.get(dock + "#" + number), false);
    fleet.boat(code, boats.save(boat).id());
  }

  @Given("a boat is moored in berth {int} of the dock {string}")
  public void aBoatIsMoored(int number, String dock) {
    BoatStatus atTheDock =
        new BoatStatus(FULL_BATTERY, fleet.dock(dock), null, true, true, List.of());
    Boat boat =
        Boat.restore(
            UUID.randomUUID(),
            "M-" + UUID.randomUUID().toString().substring(0, 8),
            BoatType.STANDARD,
            fleet.dock(dock),
            BoatState.IN_USE,
            atTheDock);
    boat.endTrip(berthIds.get(dock + "#" + number), false);
    boats.save(boat);
  }

  @Given("the end user is on a trip on the {word} boat {string} since {int}:{int}")
  public void theEndUserIsOnATrip(String type, String code, int hour, int minute) {
    customers.findOrRegister(DevTokens.profileOf(subject));
    customers.linkGatewayCustomer(subject, "cus_bdd_" + subject);
    customers.savePaymentMethod(subject, ACCEPTING_CARD, CARD_EXPIRY);
    BoatType boatType = BoatType.valueOf(type);
    Boat boat =
        boats.save(
            Boat.restore(
                UUID.randomUUID(), code, boatType, fleet.homeDock(), BoatState.IN_USE, null));
    fleet.boat(code, boat.id());
    Instant unlocked = TODAY.atTime(hour, minute).atZone(clock.getZone()).toInstant();
    trip =
        trips.save(
            Trip.start(
                subject, boat.id(), boatType, unlocked, RulesOfUse.DEFAULT.maxTripMinutes(), 1));
    deposits.hold(subject, trip.id(), boatType);
  }

  @Given(
      "^the boat \"([^\"]*)\" reports being at the dock \"([^\"]*)\""
          + " with (\\d+) % battery, (plugged in|not plugged in)(, with a fault)?$")
  public void theBoatReportsBeingAtTheDock(
      String code, String dock, int battery, String charger, String fault) {
    List<String> faults = fault == null ? List.of() : List.of("MOTOR");
    boatService.recordStatus(
        code,
        new BoatStatus(
            battery, fleet.dock(dock), null, false, charger.equals("plugged in"), faults));
  }

  @Given("the boat {string} reports being on the canal at {double}, {double}")
  public void theBoatReportsBeingOnTheCanal(String code, double latitude, double longitude) {
    boatService.recordStatus(
        code,
        new BoatStatus(
            FULL_BATTERY, null, new Position(latitude, longitude), false, false, List.of()));
  }

  @When("the user looks at the free berths of each dock")
  public void theUserLooksAtFreeBerths() throws Exception {
    response =
        mockMvc.perform(
            get("/api/v1/docks/free-berths")
                .header(HttpHeaders.AUTHORIZATION, devTokens.bearer(Role.END_USER)));
  }

  @When("the end user looks at their trip at {int}:{int}")
  public void theEndUserLooksAtTheirTrip(int hour, int minute) throws Exception {
    setTime(LocalTime.of(hour, minute));
    response =
        mockMvc.perform(get("/api/v1/trips/current").header(HttpHeaders.AUTHORIZATION, bearer()));
  }

  /** A berth of a dock the scenario did not create stands for a berth that does not exist. */
  @When("the end user ends the trip in berth {int} of the dock {string} at {int}:{int}:{int}")
  public void theEndUserEndsTheTrip(int berth, String dock, int hour, int minute, int second)
      throws Exception {
    setTime(LocalTime.of(hour, minute, second));
    UUID berthId = berthIds.getOrDefault(dock + "#" + berth, UUID.randomUUID());
    response =
        mockMvc.perform(
            post("/api/v1/trips/current/end")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"berthId\":\"%s\"}".formatted(berthId))
                .header(HttpHeaders.AUTHORIZATION, bearer()));
  }

  /** US-38: ends the trip reporting a problem, with or without a note. */
  @When(
      "^the end user ends the trip in berth (\\d+) of the dock \"([^\"]*)\" at (\\d+):(\\d+):(\\d+)"
          + " reporting an? (ENGINE|HULL|BATTERY|OTHER) problem(?:: \"([^\"]*)\")?$")
  public void theEndUserEndsTheTripReportingAProblem(
      int berth, String dock, int hour, int minute, int second, String category, String note)
      throws Exception {
    setTime(LocalTime.of(hour, minute, second));
    UUID berthId = berthIds.get(dock + "#" + berth);
    String problem =
        note == null
            ? "{\"category\":\"%s\"}".formatted(category)
            : "{\"category\":\"%s\",\"note\":\"%s\"}".formatted(category, note);
    response =
        mockMvc.perform(
            post("/api/v1/trips/current/end")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"berthId\":\"%s\",\"problem\":%s}".formatted(berthId, problem))
                .header(HttpHeaders.AUTHORIZATION, bearer()));
  }

  @Then(
      "^the REPAIR ticket of the boat \"([^\"]*)\" shows an? (ENGINE|HULL|BATTERY|OTHER) problem"
          + "(?:: \"([^\"]*)\"| with no note)$")
  public void theRepairTicketShows(String code, String category, String note) throws Exception {
    response.andExpect(status().isOk());
    Ticket repair =
        tickets
            .findByBoatIdAndTypeAndStatus(fleet.boat(code), TicketType.REPAIR, TicketStatus.OPEN)
            .orElseThrow();
    assertThat(repair.reportedProblem())
        .contains(new ReportedProblem(ProblemCategory.valueOf(category), note));
  }

  @Then("the boat {string} is moored in berth {int} of the dock {string}")
  public void theBoatIsMooredIn(String code, int berth, String dock) throws Exception {
    response.andExpect(status().isOk());
    assertThat(boats.findById(fleet.boat(code)).orElseThrow().berthId())
        .contains(berthIds.get(dock + "#" + berth));
  }

  @Then("the dock {string} shows {int} free berth(s)")
  public void theDockShowsFreeBerths(String dock, int free) throws Exception {
    response
        .andExpect(status().isOk())
        .andExpect(
            jsonPath("$[?(@.dockId == '%s')].freeBerths".formatted(fleet.dock(dock))).value(free));
  }

  @Then("the trip on the boat {string} that started at {int}:{int} is shown with {int} % battery")
  public void theTripIsShown(String code, int hour, int minute, int battery) throws Exception {
    Instant started = TODAY.atTime(hour, minute).atZone(clock.getZone()).toInstant();
    response
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.boatCode").value(code))
        .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
        .andExpect(jsonPath("$.startedAt").value(started.toString()))
        .andExpect(jsonPath("$.batteryPercent").value(battery));
  }

  @Then("the trip ends with a price of {bigdecimal} €")
  public void theTripEndsWithAPrice(BigDecimal price) throws Exception {
    response
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("ENDED"))
        .andExpect(jsonPath("$.price.totalCents").value(cents(price)));
  }

  @Then("a lock command is sent to the boat {string}")
  public void aLockCommandIsSent(String code) {
    assertThat(boatControl.isLocked(code)).isTrue();
  }

  @Then("the deposit pays {bigdecimal} € and {bigdecimal} € of it is released")
  public void theDepositPays(BigDecimal captured, BigDecimal released) {
    assertThat(payments.findByTripIdAndKind(trip.id(), PaymentKind.CAPTURE))
        .map(Payment::amountCents)
        .contains(cents(captured));
    assertThat(payments.findByTripIdAndKind(trip.id(), PaymentKind.RELEASE))
        .map(Payment::amountCents)
        .contains(cents(released));
  }

  @Then("the boat {string} is left {word}")
  public void theBoatIsLeft(String code, String state) throws Exception {
    response.andExpect(status().isOk()).andExpect(jsonPath("$.boatState").value(state));
    assertThat(boats.findById(fleet.boat(code)))
        .map(Boat::state)
        .contains(BoatState.valueOf(state));
  }

  @Then("the request is refused because there is no trip in progress")
  public void refusedWithoutATrip() throws Exception {
    response.andExpect(status().isNotFound());
  }

  @Then("the end is refused because the boat is {word}")
  public void theEndIsRefused(String reason) throws Exception {
    response.andExpect(status().isConflict()).andExpect(jsonPath("$.reason").value(reason));
  }

  @Then("the nearest dock with a free berth is {string}")
  public void theNearestDockIs(String dock) throws Exception {
    response.andExpect(jsonPath("$.nearestDock.dockId").value(fleet.dock(dock).toString()));
  }

  @Then("the trip is still in progress, with the boat in use and nothing charged")
  public void theTripIsStillInProgress() {
    assertThat(trips.findById(trip.id())).map(Trip::status).contains(TripStatus.IN_PROGRESS);
    assertThat(boats.findById(trip.boatId())).map(Boat::state).contains(BoatState.IN_USE);
    assertThat(payments.findByTripIdAndKind(trip.id(), PaymentKind.CAPTURE)).isEmpty();
    assertThat(payments.findByTripIdAndKind(trip.id(), PaymentKind.RELEASE)).isEmpty();
  }
}
