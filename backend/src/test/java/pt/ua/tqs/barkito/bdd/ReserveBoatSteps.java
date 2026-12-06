package pt.ua.tqs.barkito.bdd;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.cucumber.java.After;
import io.cucumber.java.Before;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import pt.ua.tqs.barkito.accounts.models.Customer;
import pt.ua.tqs.barkito.accounts.models.Role;
import pt.ua.tqs.barkito.accounts.repository.CustomerRepository;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.repository.BoatRepository;
import pt.ua.tqs.barkito.trips.models.Reservation;
import pt.ua.tqs.barkito.trips.models.ReservationStatus;
import pt.ua.tqs.barkito.trips.repository.ReservationRepository;

/**
 * Steps of reserve_boat.feature (US-10). Each scenario acts as an end user of its own, because the
 * database is shared by every scenario. The payment method and the debt (BR2) are stored on the
 * customer's account (US-16); the birth date (BR1) is the one stored on it. Expired reservations
 * are stored directly, since expiring them is BRK-51.
 */
public class ReserveBoatSteps {

  private static final LocalDate TODAY = LocalDate.of(2026, 11, 29);
  private static final String URL = "/api/v1/reservations";

  /** A saved card that is still valid (BR2), with the fake gateway's test card expiry. */
  private static final YearMonth CARD_EXPIRY = YearMonth.of(2034, 12);

  private static final LocalDate BIRTH_DATE = LocalDate.of(2001, 3, 4);
  private static final Instant REGISTERED_AT = Instant.parse("2026-11-05T10:15:30Z");

  @Autowired private MockMvc mockMvc;

  @Autowired private DevTokens devTokens;

  @Autowired private TestClock clock;

  @Autowired private ScenarioFleet fleet;

  @Autowired private BoatRepository boats;

  @Autowired private CustomerRepository customers;

  @Autowired private ReservationRepository reservations;

  private String customer;
  private ResultActions response;
  private List<Integer> concurrentStatuses;

  @Before
  public void aNewEndUser() {
    customer = "user-" + UUID.randomUUID();
  }

  /** The end user of this scenario, shared with the steps of US-11. */
  String customer() {
    return customer;
  }

  @After
  public void backToTheSystemClock() {
    clock.reset();
  }

  @Given("^it is (\\d{2}:\\d{2})$")
  public void itIs(String time) {
    clock.set(instantAt(TODAY, time));
  }

  @Given("the user has a saved payment method")
  public void theUserHasASavedPaymentMethod() {
    saveAccount(customer, true, 0);
  }

  @Given("the user is {int} years old")
  public void theUserIsYearsOld(int age) {
    saveBirthDate(customer, today().minusYears(age));
  }

  @Given("the user has a debt of {bigdecimal} €")
  public void theUserHasADebtOf(BigDecimal debt) {
    saveAccount(customer, true, debt.movePointRight(2).intValueExact());
  }

  @Given("the user has no payment method")
  public void theUserHasNoPaymentMethod() {
    saveAccount(customer, false, 0);
  }

  /** Stores the birth date on the account (BR1), keeping the card and the debt it already has. */
  private void saveBirthDate(String subject, LocalDate birthDate) {
    Customer account =
        customers
            .findByIdpSubject(subject)
            .orElseGet(
                () ->
                    Customer.register(
                        subject, "Ana Silva", "ana@example.com", birthDate, REGISTERED_AT));
    customers.save(
        Customer.restore(
            account.id(),
            subject,
            account.name(),
            account.email(),
            birthDate,
            account.createdAt(),
            account.gatewayCustomerId(),
            account.paymentMethodId(),
            account.paymentMethodExpiry(),
            account.debtCents()));
  }

  /** Stores the account as if the card had been saved through the wallet (US-16). */
  private void saveAccount(String subject, boolean withCard, int debtCents) {
    Customer account =
        customers
            .findByIdpSubject(subject)
            .orElseGet(
                () ->
                    Customer.register(
                        subject, "Ana Silva", "ana@example.com", BIRTH_DATE, REGISTERED_AT));
    customers.save(
        Customer.restore(
            account.id(),
            subject,
            account.name(),
            account.email(),
            account.birthDate(),
            account.createdAt(),
            "cus_test",
            withCard ? "pm_test" : null,
            withCard ? CARD_EXPIRY : null,
            debtCents));
  }

  @Given("the user has reserved the boat {string}")
  public void theUserHasReservedTheBoat(String code) throws Exception {
    reserve(customer, fleet.boat(code)).andExpect(status().isCreated());
  }

  @Given("^a reservation of the user expired (today|yesterday) at (\\d{2}:\\d{2})$")
  public void aReservationOfTheUserExpired(String day, String time) {
    LocalDate date = "today".equals(day) ? today() : today().minusDays(1);
    Instant end = instantAt(date, time);
    reservations.save(
        new Reservation(
            UUID.randomUUID(),
            customer,
            fleet.boat("R-01"),
            BoatType.STANDARD,
            ReservationStatus.EXPIRED,
            end.minus(Reservation.HOLD),
            end));
  }

  @When("the user reserves the boat {string}")
  public void theUserReservesTheBoat(String code) throws Exception {
    response = reserve(customer, fleet.boat(code));
  }

  @When("{int} users reserve the boat {string} at the same time")
  public void usersReserveAtTheSameTime(int users, String code) throws Exception {
    UUID boatId = fleet.boat(code);
    ExecutorService pool = Executors.newFixedThreadPool(users);
    CountDownLatch start = new CountDownLatch(1);
    try {
      List<Future<Integer>> results = new ArrayList<>();
      for (int i = 0; i < users; i++) {
        String someone = "user-" + UUID.randomUUID();
        saveAccount(someone, true, 0);
        Callable<Integer> attempt =
            () -> {
              start.await();
              return reserve(someone, boatId).andReturn().getResponse().getStatus();
            };
        results.add(pool.submit(attempt));
      }
      start.countDown();
      concurrentStatuses = new ArrayList<>();
      for (Future<Integer> result : results) {
        concurrentStatuses.add(result.get());
      }
    } finally {
      pool.shutdownNow();
    }
  }

  @Then("the reservation is accepted")
  public void theReservationIsAccepted() throws Exception {
    response.andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("ACTIVE"));
  }

  @Then("the reservation is refused with status {int}")
  public void theReservationIsRefused(int expected) throws Exception {
    response.andExpect(status().is(expected));
  }

  @Then("^the reservation expires at (\\d{2}:\\d{2})$")
  public void theReservationExpiresAt(String time) throws Exception {
    String body = response.andReturn().getResponse().getContentAsString();
    Instant expiresAt = Instant.parse(JsonPath.read(body, "$.expiresAt"));
    assertThat(expiresAt).isEqualTo(instantAt(today(), time));
  }

  @Then("^the boat \"([^\"]*)\" is (AVAILABLE|RESERVED|CHARGING|IN_USE|INACTIVE|REPAIR_REQUIRED)$")
  public void theBoatIs(String code, String state) {
    assertThat(boats.findById(fleet.boat(code)).orElseThrow().state())
        .isEqualTo(BoatState.valueOf(state));
  }

  @Then("exactly {int} reservation is accepted")
  public void exactlyReservationsAreAccepted(int accepted) {
    assertThat(concurrentStatuses)
        .filteredOn(s -> s == HttpStatus.CREATED.value())
        .hasSize(accepted);
  }

  @Then("the other {int} are refused with status {int}")
  public void theOthersAreRefused(int others, int expected) {
    assertThat(concurrentStatuses).filteredOn(s -> s == expected).hasSize(others);
  }

  private ResultActions reserve(String subject, UUID boatId) throws Exception {
    return mockMvc.perform(
        post(URL)
            .header(HttpHeaders.AUTHORIZATION, devTokens.bearer(Role.END_USER, subject))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"boatId\": \"%s\"}".formatted(boatId)));
  }

  private LocalDate today() {
    return LocalDate.ofInstant(clock.instant(), clock.getZone());
  }

  private Instant instantAt(LocalDate date, String time) {
    return date.atTime(LocalTime.parse(time)).atZone(clock.getZone()).toInstant();
  }
}
