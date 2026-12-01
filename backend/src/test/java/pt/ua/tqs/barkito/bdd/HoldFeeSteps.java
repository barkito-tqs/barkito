package pt.ua.tqs.barkito.bdd;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.math.BigDecimal;
import java.time.YearMonth;
import org.springframework.beans.factory.annotation.Autowired;
import pt.ua.tqs.barkito.accounts.application.CustomerService;
import pt.ua.tqs.barkito.accounts.models.ReserveOrUnlockRefusedException;
import pt.ua.tqs.barkito.payments.adapter.fake.FakePaymentGateway;
import pt.ua.tqs.barkito.payments.application.HoldFeeService;
import pt.ua.tqs.barkito.payments.models.Payment;
import pt.ua.tqs.barkito.payments.models.PaymentKind;
import pt.ua.tqs.barkito.payments.models.PaymentStatus;
import pt.ua.tqs.barkito.payments.repository.PaymentRepository;
import pt.ua.tqs.barkito.trips.models.Reservation;
import pt.ua.tqs.barkito.trips.repository.ReservationRepository;

/**
 * Steps for hold_fee_for_ended_reservations.feature (US-19, BRK-57). The end user and their
 * reservation come from the steps of US-10 and US-11. The hold fees are charged here instead of
 * waiting for {@code HoldFeeChargeJob}; when the job charged one first, the result is the same.
 */
public class HoldFeeSteps {

  private static final YearMonth CARD_EXPIRY = YearMonth.of(2034, 12);

  @Autowired private ReserveBoatSteps reservation;

  @Autowired private CustomerService customerService;

  @Autowired private HoldFeeService holdFeeService;

  @Autowired private PaymentRepository paymentRepository;

  @Autowired private ReservationRepository reservationRepository;

  private static int cents(BigDecimal euros) {
    return euros.movePointRight(2).intValueExact();
  }

  private Payment holdFee() {
    Reservation latest =
        reservationRepository
            .findFirstByCustomerIdOrderByStartedAtDesc(reservation.customer())
            .orElseThrow();
    return paymentRepository
        .findByReservationIdAndKind(latest.id(), PaymentKind.HOLD_FEE)
        .orElseThrow();
  }

  @Given("the user's card now declines payments")
  public void theCardNowDeclines() {
    customerService.savePaymentMethod(
        reservation.customer(), FakePaymentGateway.DECLINING_PAYMENT_METHOD, CARD_EXPIRY);
  }

  @When("the hold fees are charged")
  public void theHoldFeesAreCharged() {
    holdFeeService.pendingHoldFees().forEach(holdFeeService::charge);
  }

  @Then("{bigdecimal} € is charged to the user's card for the reservation")
  public void isChargedToTheCard(BigDecimal euros) {
    assertThat(holdFee())
        .extracting(Payment::status, Payment::amountCents)
        .containsExactly(PaymentStatus.CAPTURED, cents(euros));
  }

  @Then("the hold fee of {bigdecimal} € is declined")
  public void theHoldFeeIsDeclined(BigDecimal euros) {
    assertThat(holdFee())
        .extracting(Payment::status, Payment::amountCents)
        .containsExactly(PaymentStatus.FAILED, cents(euros));
  }

  @Then("the user's debt is {bigdecimal} €")
  public void theDebtIs(BigDecimal euros) {
    assertThat(customerService.findOrRegister(reservation.customer()).debtCents())
        .isEqualTo(cents(euros));
  }

  @Then("the user may no longer reserve or unlock a boat")
  public void mayNoLongerReserveOrUnlock() {
    assertThatThrownBy(() -> customerService.requireCanReserveOrUnlock(reservation.customer()))
        .isInstanceOf(ReserveOrUnlockRefusedException.class);
  }
}
