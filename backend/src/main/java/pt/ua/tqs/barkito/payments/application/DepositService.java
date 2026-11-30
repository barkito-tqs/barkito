package pt.ua.tqs.barkito.payments.application;

import java.time.Clock;
import java.util.EnumSet;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.tqs.barkito.accounts.application.CustomerService;
import pt.ua.tqs.barkito.accounts.models.Customer;
import pt.ua.tqs.barkito.fleet.models.BoatType;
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
 * {@link PaymentGatewayException} to 502. Every call to the gateway carries an idempotency key
 * built from the trip, so a retry after a timeout or a rollback does not move the money twice. The
 * deposit pays for the trip up to its amount and the rest of it is released; what exceeds it is
 * charged at once, and only what cannot be charged becomes debt (BR2).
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
    Customer customer = customers.findOrRegister(idpSubject);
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
   * what exceeds it. When the capture fails, the authorisation is released, as best effort, and the
   * whole amount due is charged instead. An amount that cannot be charged, or an account with no
   * saved card, becomes the account's debt. The deposit is read locked, so that two settlements of
   * the same trip queue and the second one is refused.
   *
   * @throws IllegalStateException when the trip has no deposit or it was already settled
   * @throws IllegalArgumentException when the amount due is negative
   */
  public void settle(UUID tripId, int amountDueCents) {
    Payment deposit =
        payments
            .findLockedByTripIdAndKind(tripId, PaymentKind.DEPOSIT)
            .orElseThrow(() -> new IllegalStateException("This trip has no deposit"));
    if (payments.existsByTripIdAndKindIn(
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
    int toCharge;
    try {
      if (captured > 0) {
        gateway.capture(reference, captured, CAPTURE_KEY + tripId);
      } else {
        gateway.cancelAuthorisation(reference, CANCEL_KEY + tripId);
      }
      if (captured > 0) {
        record(
            customerId, tripId, PaymentKind.CAPTURE, PaymentStatus.CAPTURED, captured, reference);
      }
      if (released > 0) {
        record(
            customerId, tripId, PaymentKind.RELEASE, PaymentStatus.RELEASED, released, reference);
      }
      toCharge = amountDueCents - captured;
    } catch (PaymentGatewayException e) {
      record(customerId, tripId, PaymentKind.CAPTURE, PaymentStatus.FAILED, captured, reference);
      if (captured > 0) {
        cancelQuietly(reference, tripId);
      }
      toCharge = amountDueCents;
    }
    if (toCharge > 0) {
      chargeOrRecordDebt(customerId, tripId, toCharge);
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
    } catch (PaymentGatewayException e) {
      record(customerId, tripId, PaymentKind.CHARGE, PaymentStatus.FAILED, cents, null);
      customers.addDebt(customerId, cents);
    }
  }

  private void cancelQuietly(String reference, UUID tripId) {
    try {
      gateway.cancelAuthorisation(reference, CANCEL_KEY + tripId);
    } catch (PaymentGatewayException e) {
      LOG.warn("Could not release the deposit of trip {} after a failed capture", tripId, e);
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
