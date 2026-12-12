package pt.ua.tqs.barkito.payments.application;

import java.time.Clock;
import java.util.EnumSet;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.tqs.barkito.accounts.application.CustomerService;
import pt.ua.tqs.barkito.accounts.models.Customer;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.payments.models.ChargeDeclinedException;
import pt.ua.tqs.barkito.payments.models.DepositDeclinedException;
import pt.ua.tqs.barkito.payments.models.Payment;
import pt.ua.tqs.barkito.payments.models.PaymentGatewayException;
import pt.ua.tqs.barkito.payments.models.PaymentKind;
import pt.ua.tqs.barkito.payments.models.PaymentStatus;
import pt.ua.tqs.barkito.payments.port.PaymentGateway;
import pt.ua.tqs.barkito.payments.repository.PaymentRepository;

/**
 * US-17: the deposit of a trip (BR13). Unlocking (US-12) calls {@link #hold} before it sends the
 * unlock command, and calls {@code settle(tripId, 0)} if the unlock then fails. Ending a trip
 * (US-13) calls {@link #settle} with the trip price. Both join the caller's transaction: a caller
 * that rolls back after {@link #hold} must call {@code settle(tripId, 0)} first, or the deposit row
 * is lost while the card stays authorised. Callers map {@link DepositDeclinedException} to 422 and
 * {@link PaymentGatewayException} to 502. The deposit pays for the trip up to its amount and the
 * rest of it is released; what exceeds it is charged at once, and only what the card declines
 * becomes debt (BR2).
 *
 * <p>Failures of the gateway follow one rule. Only a decline, where the gateway answers that no
 * money moved, is handled here: a declined deposit refuses the unlock and a declined charge becomes
 * debt. Any other failure (a timeout, a 5xx, an unexpected state) may hide money that did move, so
 * nothing is compensated: {@link PaymentGatewayException} reaches the caller, which rolls back and
 * may retry. Every call to the gateway carries an idempotency key built from the trip, so retrying
 * a whole {@link #settle} within the gateway's 24-hour window does not move the money twice.
 *
 * <p>Known limits, left on purpose: an authorisation the gateway made before a timeout, or before
 * the caller rolled back, stays on the card until it expires (about 7 days) with no money taken;
 * and a retry after the 24-hour window can fail on a capture that already went through, which is
 * then resolved by hand but never charges twice.
 */
@Service
@Transactional
public class DepositService {

  private static final Logger LOG = LoggerFactory.getLogger(DepositService.class);
  private static final String DEPOSIT_KEY = "deposit-";
  private static final String CAPTURE_KEY = "capture-";
  private static final String CANCEL_KEY = "cancel-";
  private static final String CHARGE_KEY = "charge-";

  private final CustomerService customers;
  private final PaymentGateway gateway;
  private final PaymentRepository payments;
  private final Clock clock;

  public DepositService(
      CustomerService customers, PaymentGateway gateway, PaymentRepository payments, Clock clock) {
    this.customers = customers;
    this.gateway = gateway;
    this.payments = payments;
    this.clock = clock;
  }

  /**
   * Authorises the deposit of the boat type on the account's saved card. Nothing is recorded when
   * it fails. Callers check {@link CustomerService#requireCanReserveOrUnlock} first.
   *
   * @throws DepositDeclinedException when the card declines the deposit
   * @throws PaymentGatewayException when the gateway fails
   * @throws IllegalStateException when the account has no payment method or the trip already has a
   *     deposit
   */
  public void hold(String idpSubject, UUID tripId, BoatType type) {
    if (payments.findByTripIdAndKind(tripId, PaymentKind.DEPOSIT).isPresent()) {
      throw new IllegalStateException("This trip already has a deposit");
    }
    Customer customer = customers.find(idpSubject);
    if (customer.paymentMethodId() == null) {
      throw new IllegalStateException("A deposit needs a saved payment method");
    }
    int cents = type.depositCents();
    // The card is part of the key: the gateway keeps declines too, and a new card must be tried.
    String key = DEPOSIT_KEY + tripId + "-" + customer.paymentMethodId();
    String reference =
        gateway.authoriseDeposit(
            customer.gatewayCustomerId(), customer.paymentMethodId(), cents, key);
    record(customer.id(), tripId, PaymentKind.DEPOSIT, PaymentStatus.AUTHORISED, cents, reference);
  }

  /**
   * Pays for a trip from its deposit: captures up to the deposit, releases the rest, and charges
   * what exceeds it. A PENDING charge of that excess, left by an earlier settlement after the
   * commit (BR16), is taken first and this returns once it is closed. An amount the card declines,
   * or an account with no saved card, becomes the account's debt. The deposit is read locked, so
   * that two settlements of the same trip queue and the second one is refused. When the capture or
   * the release fails, nothing is recorded and nothing is charged: a timeout may hide a capture
   * that went through, so the caller retries, and the idempotency keys keep the retry from moving
   * the money twice.
   *
   * @throws IllegalStateException when the trip has no deposit or it was already settled
   * @throws IllegalArgumentException when the amount due is negative
   * @throws PaymentGatewayException when the capture, the release or the charge fails without a
   *     decline
   */
  public void settle(UUID tripId, int amountDueCents) {
    Payment deposit =
        payments
            .findLockedByTripIdAndKind(tripId, PaymentKind.DEPOSIT)
            .orElseThrow(() -> new IllegalStateException("This trip has no deposit"));
    // BR16: the capture went through but the charge of the excess did not. A later settlement only
    // has to take that charge.
    Optional<Payment> pendingCharge =
        payments.findLockedByTripIdAndKindAndStatus(
            tripId, PaymentKind.CHARGE, PaymentStatus.PENDING);
    if (pendingCharge.isPresent()) {
      chargePending(tripId, deposit.customerId(), pendingCharge.get());
      return;
    }
    // BR16: a capture this service failed to take is PENDING; the retry settles that row in place.
    Optional<Payment> unsettled =
        payments.findLockedByTripIdAndKindAndStatus(
            tripId, PaymentKind.CAPTURE, PaymentStatus.PENDING);
    if (unsettled.isEmpty()
        && payments.existsByTripIdAndKindIn(
            tripId, EnumSet.of(PaymentKind.CAPTURE, PaymentKind.RELEASE))) {
      throw new IllegalStateException("This trip's deposit was already settled");
    }
    if (amountDueCents < 0) {
      throw new IllegalArgumentException("The amount due cannot be negative");
    }
    UUID customerId = deposit.customerId();
    String reference = deposit.gatewayReference();
    int captured = Math.min(amountDueCents, deposit.amountCents());
    int released = deposit.amountCents() - captured;
    if (captured > 0) {
      gateway.capture(reference, captured, CAPTURE_KEY + tripId);
      if (unsettled.isPresent()) {
        unsettled.get().settle(PaymentStatus.CAPTURED, reference);
        payments.save(unsettled.get());
      } else {
        record(
            customerId, tripId, PaymentKind.CAPTURE, PaymentStatus.CAPTURED, captured, reference);
      }
    } else {
      gateway.cancelAuthorisation(reference, CANCEL_KEY + tripId);
    }
    if (released > 0) {
      record(customerId, tripId, PaymentKind.RELEASE, PaymentStatus.RELEASED, released, reference);
    }
    int toCharge = amountDueCents - captured;
    if (toCharge > 0) {
      chargeOrRecordDebt(customerId, tripId, toCharge);
    }
  }

  /**
   * BR16: the settlement of a trip that ended in a transaction that has already committed (the one
   * that read the telemetry). Spring still has that transaction's resources bound to the thread in
   * the after-commit phase, where they are unusable, so this runs in a transaction of its own.
   *
   * <p>When the gateway fails, a PENDING capture for the amount is recorded for the trip, so the
   * debt is visible and can be retried, and this returns false: the caller does not tell the end
   * user that they paid something that was not charged.
   *
   * @return whether the deposit was settled
   */
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public boolean settleAfterCommit(UUID tripId, int amountDueCents) {
    try {
      settle(tripId, amountDueCents);
      return true;
    } catch (PaymentGatewayException failure) {
      recordUnsettled(tripId, amountDueCents);
      LOG.error(
          "Could not settle the price of trip {}; a pending capture is kept", tripId, failure);
      return false;
    }
  }

  /**
   * What the gateway did not take, kept for the operator and for the retry {@link #settle} makes
   * (BR16). Two shapes, never both: a PENDING capture when the settlement did not get that far, or
   * a PENDING charge for what the deposit does not cover when the capture went through and only the
   * charge failed. Nothing is recorded when there is nothing to settle.
   */
  private void recordUnsettled(UUID tripId, int amountDueCents) {
    Optional<Payment> maybeDeposit =
        payments.findLockedByTripIdAndKind(tripId, PaymentKind.DEPOSIT);
    if (maybeDeposit.isEmpty() || amountDueCents <= 0 || maybeDeposit.get().amountCents() <= 0) {
      return;
    }
    Payment deposit = maybeDeposit.get();
    int captureAmount = Math.min(amountDueCents, deposit.amountCents());
    if (!payments.existsByTripIdAndKindIn(
        tripId, EnumSet.of(PaymentKind.CAPTURE, PaymentKind.RELEASE))) {
      payments.save(
          Payment.record(
              deposit.customerId(),
              tripId,
              PaymentKind.CAPTURE,
              PaymentStatus.PENDING,
              captureAmount,
              deposit.gatewayReference(),
              clock.instant()));
      return;
    }
    int excess = amountDueCents - captureAmount;
    if (excess > 0 && !payments.existsByTripIdAndKindIn(tripId, EnumSet.of(PaymentKind.CHARGE))) {
      payments.save(
          Payment.record(
              deposit.customerId(),
              tripId,
              PaymentKind.CHARGE,
              PaymentStatus.PENDING,
              excess,
              null,
              clock.instant()));
    }
  }

  /** Takes a PENDING charge of the excess over the deposit, closing that row (BR16, BR2). */
  private void chargePending(UUID tripId, UUID customerId, Payment pendingCharge) {
    Customer customer = customers.find(customerId);
    int cents = pendingCharge.amountCents();
    if (customer.paymentMethodId() == null) {
      pendingCharge.settle(PaymentStatus.FAILED, null);
      payments.save(pendingCharge);
      customers.addDebt(customerId, cents);
      return;
    }
    try {
      String reference =
          gateway.charge(
              customer.gatewayCustomerId(), customer.paymentMethodId(), cents, CHARGE_KEY + tripId);
      pendingCharge.settle(PaymentStatus.CAPTURED, reference);
      payments.save(pendingCharge);
    } catch (ChargeDeclinedException e) {
      pendingCharge.settle(PaymentStatus.FAILED, null);
      payments.save(pendingCharge);
      customers.addDebt(customerId, cents);
    }
  }

  private void chargeOrRecordDebt(UUID customerId, UUID tripId, int cents) {
    Customer customer = customers.find(customerId);
    if (customer.paymentMethodId() == null) {
      record(customerId, tripId, PaymentKind.CHARGE, PaymentStatus.FAILED, cents, null);
      customers.addDebt(customerId, cents);
      return;
    }
    try {
      String reference =
          gateway.charge(
              customer.gatewayCustomerId(), customer.paymentMethodId(), cents, CHARGE_KEY + tripId);
      record(customerId, tripId, PaymentKind.CHARGE, PaymentStatus.CAPTURED, cents, reference);
    } catch (ChargeDeclinedException e) {
      record(customerId, tripId, PaymentKind.CHARGE, PaymentStatus.FAILED, cents, null);
      customers.addDebt(customerId, cents);
    }
  }

  private void record(
      UUID customerId,
      UUID tripId,
      PaymentKind kind,
      PaymentStatus status,
      int cents,
      String reference) {
    payments.save(
        Payment.record(customerId, tripId, kind, status, cents, reference, clock.instant()));
  }
}
