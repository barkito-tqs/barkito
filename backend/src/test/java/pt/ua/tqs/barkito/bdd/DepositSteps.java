package pt.ua.tqs.barkito.bdd;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import pt.ua.tqs.barkito.accounts.application.CustomerService;
import pt.ua.tqs.barkito.accounts.models.ReserveOrUnlockRefusedException;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.payments.adapter.fake.FakePaymentGateway;
import pt.ua.tqs.barkito.payments.application.DepositService;
import pt.ua.tqs.barkito.payments.models.DepositDeclinedException;
import pt.ua.tqs.barkito.payments.models.Payment;
import pt.ua.tqs.barkito.payments.models.PaymentKind;
import pt.ua.tqs.barkito.payments.models.PaymentStatus;
import pt.ua.tqs.barkito.payments.repository.PaymentRepository;

/**
 * Steps for deposit_held_and_settled.feature (US-17, BRK-55). Each scenario has an end user and a
 * trip of its own; the trip is only an id until US-12 adds trips.
 */
public class DepositSteps {

  private static final BigDecimal CENTS_PER_EURO = BigDecimal.valueOf(100);
  private static final YearMonth CARD_EXPIRY = YearMonth.of(2034, 12);
  private static final String ACCEPTING_CARD = "pm_fake_accept";

  @Autowired private CustomerService customerService;

  @Autowired private DepositService depositService;

  @Autowired private PaymentRepository paymentRepository;

  private final String subject = "bdd-deposit-user-" + UUID.randomUUID();
  private final UUID trip = UUID.randomUUID();
  private RuntimeException holdFailure;

  private static int cents(BigDecimal euros) {
    return euros.multiply(CENTS_PER_EURO).intValueExact();
  }

  private void endUserWithCard(String paymentMethodId) {
    customerService.findOrRegister(DevTokens.profileOf(subject));
    customerService.linkGatewayCustomer(subject, "cus_bdd_" + subject);
    customerService.savePaymentMethod(subject, paymentMethodId, CARD_EXPIRY);
  }

  private Optional<Payment> movement(PaymentKind kind) {
    return paymentRepository.findByTripIdAndKind(trip, kind);
  }

  private int amountOf(PaymentKind kind) {
    return movement(kind).map(Payment::amountCents).orElse(0);
  }

  @Given("an end user whose card accepts payments")
  public void anEndUserWhoseCardAccepts() {
    endUserWithCard(ACCEPTING_CARD);
  }

  @Given("an end user whose card declines payments")
  public void anEndUserWhoseCardDeclines() {
    endUserWithCard(FakePaymentGateway.DECLINING_PAYMENT_METHOD);
  }

  @Given("the end user's card now declines payments")
  public void theCardNowDeclines() {
    customerService.savePaymentMethod(
        subject, FakePaymentGateway.DECLINING_PAYMENT_METHOD, CARD_EXPIRY);
  }

  @When("a trip on a {word} boat starts")
  public void aTripStarts(String type) {
    try {
      depositService.hold(subject, trip, BoatType.valueOf(type));
    } catch (DepositDeclinedException e) {
      holdFailure = e;
    }
  }

  @Given("a trip on a {word} boat has started")
  public void aTripHasStarted(String type) {
    depositService.hold(subject, trip, BoatType.valueOf(type));
  }

  @When("the trip ends with {bigdecimal} € due")
  public void theTripEnds(BigDecimal due) {
    depositService.settle(trip, cents(due));
  }

  @Then("a deposit of {bigdecimal} € is held on the card")
  public void aDepositIsHeld(BigDecimal deposit) {
    Payment held = movement(PaymentKind.DEPOSIT).orElseThrow();
    assertThat(held.status()).isEqualTo(PaymentStatus.AUTHORISED);
    assertThat(held.amountCents()).isEqualTo(cents(deposit));
  }

  @Then("{bigdecimal} € of the deposit is captured and {bigdecimal} € is released")
  public void capturedAndReleased(BigDecimal captured, BigDecimal released) {
    assertThat(amountOf(PaymentKind.CAPTURE)).isEqualTo(cents(captured));
    assertThat(amountOf(PaymentKind.RELEASE)).isEqualTo(cents(released));
    movement(PaymentKind.CAPTURE)
        .ifPresent(capture -> assertThat(capture.status()).isEqualTo(PaymentStatus.CAPTURED));
  }

  @Then("nothing else is charged to the card")
  public void nothingElseIsCharged() {
    assertThat(movement(PaymentKind.CHARGE)).isEmpty();
  }

  @Then("{bigdecimal} € is charged to the card")
  public void isCharged(BigDecimal charged) {
    Payment charge = movement(PaymentKind.CHARGE).orElseThrow();
    assertThat(charge.status()).isEqualTo(PaymentStatus.CAPTURED);
    assertThat(charge.amountCents()).isEqualTo(cents(charged));
  }

  @Then("the charge of {bigdecimal} € is declined")
  public void theChargeIsDeclined(BigDecimal charged) {
    Payment charge = movement(PaymentKind.CHARGE).orElseThrow();
    assertThat(charge.status()).isEqualTo(PaymentStatus.FAILED);
    assertThat(charge.amountCents()).isEqualTo(cents(charged));
  }

  @Then("the end user's debt is {bigdecimal} €")
  public void theDebtIs(BigDecimal debt) {
    assertThat(customerService.find(subject).debtCents()).isEqualTo(cents(debt));
  }

  /** BR2, through the check that reserving (US-10) and unlocking (US-12) call. */
  @Then("the end user may still reserve or unlock a boat")
  public void mayStillReserveOrUnlock() {
    assertThatCode(() -> customerService.requireCanReserveOrUnlock(subject))
        .doesNotThrowAnyException();
  }

  @Then("the end user may no longer reserve or unlock a boat")
  public void mayNoLongerReserveOrUnlock() {
    assertThatThrownBy(() -> customerService.requireCanReserveOrUnlock(subject))
        .isInstanceOf(ReserveOrUnlockRefusedException.class);
  }

  @Then("the deposit is declined")
  public void theDepositIsDeclined() {
    assertThat(holdFailure).isInstanceOf(DepositDeclinedException.class);
  }

  @Then("nothing is held on the card")
  public void nothingIsHeld() {
    assertThat(movement(PaymentKind.DEPOSIT)).isEmpty();
  }
}
