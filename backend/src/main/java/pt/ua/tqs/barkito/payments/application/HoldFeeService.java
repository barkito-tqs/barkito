package pt.ua.tqs.barkito.payments.application;

import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.tqs.barkito.accounts.application.CustomerService;
import pt.ua.tqs.barkito.accounts.models.Customer;
import pt.ua.tqs.barkito.payments.models.ChargeDeclinedException;
import pt.ua.tqs.barkito.payments.models.Payment;
import pt.ua.tqs.barkito.payments.models.PaymentGatewayException;
import pt.ua.tqs.barkito.payments.models.PaymentKind;
import pt.ua.tqs.barkito.payments.models.PaymentStatus;
import pt.ua.tqs.barkito.payments.port.PaymentGateway;
import pt.ua.tqs.barkito.payments.repository.PaymentRepository;

/**
 * US-19: the hold fee of a reservation that ended without a trip (BR8) is charged off-session to
 * the saved card, since there is no deposit, and a charge that cannot be made becomes debt (BR2).
 *
 * <p>Ending a reservation calls {@link #recordPending} inside its own transaction, which only
 * stores a PENDING movement: the reservation may end inside the transaction of a telemetry reading,
 * which must never wait for the gateway. {@link HoldFeeChargeJob} then charges each PENDING
 * movement with {@link #charge}. A decline, or an account with no saved card, records the movement
 * FAILED and adds its amount to the debt. Any other failure of the gateway may hide a charge that
 * went through, so the movement stays PENDING and is tried again with the same idempotency key,
 * which keeps the gateway from charging twice.
 */
@Service
public class HoldFeeService {
  private static final String HOLD_FEE_KEY = "hold-fee-";

  private final CustomerService customers;
  private final PaymentGateway gateway;
  private final PaymentRepository payments;
  private final Clock clock;

  public HoldFeeService(
      CustomerService customers, PaymentGateway gateway, PaymentRepository payments, Clock clock) {
    this.customers = customers;
    this.gateway = gateway;
    this.payments = payments;
    this.clock = clock;
  }

  /**
   * Records the hold fee of an ended reservation, to be charged later. A fee of 0 (BR10) needs no
   * charge and records nothing. It joins the caller's transaction.
   */
  @Transactional
  public void recordPending(UUID reservationId, String idpSubject, int cents) {
    if (cents == 0) {
      return;
    }
    Customer customer = customers.findOrRegister(idpSubject);
    payments.save(Payment.pendingHoldFee(customer.id(), reservationId, cents, clock.instant()));
  }

  /** The ids of the hold fees waiting to be charged, for {@link HoldFeeChargeJob}. */
  @Transactional(readOnly = true)
  public List<UUID> pendingHoldFees() {
    return payments.findByKindAndStatus(PaymentKind.HOLD_FEE, PaymentStatus.PENDING).stream()
        .map(Payment::id)
        .toList();
  }

  /**
   * Charges a PENDING hold fee to the saved card. The movement is read locked and left alone when
   * it is no longer PENDING, so two runs never charge it twice.
   *
   * @throws PaymentGatewayException when the gateway fails without a decline; the movement stays
   *     PENDING
   */
  @Transactional
  public void charge(UUID paymentId) {
    payments
        .findLockedById(paymentId)
        .filter(payment -> payment.status() == PaymentStatus.PENDING)
        .ifPresent(this::chargeOrRecordDebt);
  }

  private void chargeOrRecordDebt(Payment holdFee) {
    Customer customer = customers.find(holdFee.customerId());
    if (customer.paymentMethodId() == null) {
      recordDebt(holdFee);
      return;
    }
    try {
      String reference =
          gateway.charge(
              customer.gatewayCustomerId(),
              customer.paymentMethodId(),
              holdFee.amountCents(),
              HOLD_FEE_KEY + holdFee.reservationId());
      holdFee.settle(PaymentStatus.CAPTURED, reference);
    } catch (ChargeDeclinedException e) {
      recordDebt(holdFee);
    }
  }

  private void recordDebt(Payment holdFee) {
    holdFee.settle(PaymentStatus.FAILED, null);
    customers.addDebt(holdFee.customerId(), holdFee.amountCents());
  }
}
