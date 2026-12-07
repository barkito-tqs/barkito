package pt.ua.tqs.barkito.bdd;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.cucumber.java.After;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import pt.ua.tqs.barkito.accounts.models.Customer;
import pt.ua.tqs.barkito.accounts.models.Role;
import pt.ua.tqs.barkito.accounts.repository.CustomerRepository;
import pt.ua.tqs.barkito.fleet.models.UnlockCode;
import pt.ua.tqs.barkito.fleet.repository.BoatRepository;
import pt.ua.tqs.barkito.payments.models.PaymentKind;
import pt.ua.tqs.barkito.payments.repository.PaymentRepository;
import pt.ua.tqs.barkito.trips.models.Reservation;
import pt.ua.tqs.barkito.trips.models.ReservationStatus;
import pt.ua.tqs.barkito.trips.models.Trip;
import pt.ua.tqs.barkito.trips.models.TripStatus;
import pt.ua.tqs.barkito.trips.repository.ReservationRepository;
import pt.ua.tqs.barkito.trips.repository.TripRepository;

/**
 * Steps of unlock_boat.feature (US-12). The end user is the one of {@link ReserveBoatSteps}, so the
 * steps about their account, age, reservations and the clock are shared. The code is typed as the
 * QR code holds it: the six digits of the boat's unlock code.
 */
public class UnlockBoatSteps {

  private static final String URL = "/api/v1/trips";

  /** A saved card that is still valid (BR2), with the fake gateway's test card expiry. */
  private static final YearMonth CARD_EXPIRY = YearMonth.of(2034, 12);

  private static final BigDecimal CENTS_PER_EURO = BigDecimal.valueOf(100);

  /** Old enough for any boat type (BR1). */
  private static final LocalDate ADULT_BIRTH_DATE = LocalDate.of(1990, 1, 1);

  @Autowired private MockMvc mockMvc;

  @Autowired private DevTokens devTokens;

  @Autowired private ScenarioFleet fleet;

  @Autowired private ScenarioBoatControl boatControl;

  @Autowired private BoatRepository boats;

  @Autowired private CustomerRepository customers;

  @Autowired private ReservationRepository reservations;

  @Autowired private TripRepository trips;

  @Autowired private PaymentRepository payments;

  @Autowired private ReserveBoatSteps user;

  private ResultActions response;

  @After
  public void theBoatsAnswerAgain() {
    boatControl.reset();
  }

  private static int cents(BigDecimal euros) {
    return euros.multiply(CENTS_PER_EURO).intValueExact();
  }

  private String unlockCodeOf(String boat) {
    return boats.findById(fleet.boat(boat)).orElseThrow().unlockCode();
  }

  private ResultActions unlock(String subject, String code, int passengers) throws Exception {
    return mockMvc.perform(
        post(URL)
            .header(HttpHeaders.AUTHORIZATION, devTokens.bearer(Role.END_USER, subject))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"unlockCode\": \"%s\", \"passengers\": %d}".formatted(code, passengers)));
  }

  private Trip startedTrip() throws Exception {
    String body = response.andReturn().getResponse().getContentAsString();
    return trips.findById(UUID.fromString(JsonPath.read(body, "$.id"))).orElseThrow();
  }

  @Given("another user has reserved the boat {string}")
  public void anotherUserHasReservedTheBoat(String boat) throws Exception {
    String someone = "user-" + UUID.randomUUID();
    customers.save(
        Customer.restore(
            UUID.randomUUID(),
            someone,
            "Other User",
            "other@barkito.test",
            ADULT_BIRTH_DATE,
            Instant.now(),
            "cus_test",
            "pm_test",
            CARD_EXPIRY,
            0));
    mockMvc
        .perform(
            post("/api/v1/reservations")
                .header(HttpHeaders.AUTHORIZATION, devTokens.bearer(Role.END_USER, someone))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"boatId\": \"%s\"}".formatted(fleet.boat(boat))))
        .andExpect(status().isCreated());
  }

  @Given("the user has unlocked the boat {string}")
  public void theUserHasUnlockedTheBoat(String boat) throws Exception {
    unlock(user.customer(), unlockCodeOf(boat), 1).andExpect(status().isCreated());
  }

  @Given("the boat {string} does not answer the unlock command")
  public void theBoatDoesNotAnswer(String boat) {
    boatControl.stopAnswering(boat);
  }

  @When("the user types an unlock code that no boat has")
  public void theUserTypesAnUnknownCode() throws Exception {
    String code;
    do {
      code = UnlockCode.random(ThreadLocalRandom.current());
    } while (boats.findByUnlockCode(code).isPresent());
    response = unlock(user.customer(), code, 1);
  }

  @When("^the user unlocks the boat \"([^\"]*)\" with (\\d+) passengers?$")
  public void theUserUnlocksTheBoat(String boat, int passengers) throws Exception {
    response = unlock(user.customer(), unlockCodeOf(boat), passengers);
  }

  @Then("the unlock is accepted")
  public void theUnlockIsAccepted() throws Exception {
    response.andExpect(status().isCreated());
  }

  @Then("the unlock is refused with status {int}")
  public void theUnlockIsRefused(int expected) throws Exception {
    response.andExpect(status().is(expected));
  }

  @Then("^the trip starts with (\\d+) passengers?$")
  public void theTripStarts(int passengers) throws Exception {
    response
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
        .andExpect(jsonPath("$.passengers").value(passengers));
  }

  @Then("an unlock command is sent to the boat {string}")
  public void anUnlockCommandIsSent(String boat) {
    assertThat(boatControl.unlocked()).containsExactly(boat);
  }

  @Then("no unlock command is sent")
  public void noUnlockCommandIsSent() {
    assertThat(boatControl.unlocked()).isEmpty();
  }

  @Then("a deposit of {bigdecimal} € is held for the trip")
  public void aDepositIsHeldForTheTrip(BigDecimal euros) throws Exception {
    assertThat(payments.findByTripIdAndKind(startedTrip().id(), PaymentKind.DEPOSIT))
        .hasValueSatisfying(deposit -> assertThat(deposit.amountCents()).isEqualTo(cents(euros)));
  }

  @Then("the trip carries the hold fee of {bigdecimal} € of its reservation")
  public void theTripCarriesTheHoldFee(BigDecimal euros) throws Exception {
    Trip trip = startedTrip();
    Reservation reservation =
        reservations.findById(trip.reservationId().orElseThrow()).orElseThrow();
    assertThat(reservation.status()).isEqualTo(ReservationStatus.CONVERTED);
    assertThat(reservation.holdFeeCents()).isEqualTo(cents(euros));
  }

  @Then("the user has no trip in progress")
  public void theUserHasNoTripInProgress() {
    assertThat(trips.findByCustomerIdAndStatus(user.customer(), TripStatus.IN_PROGRESS)).isEmpty();
  }

  @Then("no deposit is held for the user")
  public void noDepositIsHeldForTheUser() {
    customers
        .findByIdpSubject(user.customer())
        .ifPresent(
            account ->
                assertThat(payments.findAll())
                    .noneMatch(
                        payment ->
                            payment.customerId().equals(account.id())
                                && payment.kind() == PaymentKind.DEPOSIT));
  }
}
