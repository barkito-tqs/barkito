package pt.ua.tqs.barkito.payments.port;

import java.util.UUID;
import pt.ua.tqs.barkito.payments.models.CardSetup;
import pt.ua.tqs.barkito.payments.models.CardSetupRefusedException;
import pt.ua.tqs.barkito.payments.models.CardSummary;
import pt.ua.tqs.barkito.payments.models.ChargeDeclinedException;
import pt.ua.tqs.barkito.payments.models.DepositDeclinedException;
import pt.ua.tqs.barkito.payments.models.PaymentGatewayException;

/**
 * The payment provider that holds the end users' cards (US-16) and charges them (US-17). The
 * operations that move money take an idempotency key: the gateway answers a repeated request with
 * the same key with the first result instead of moving the money again (a retry after a timeout, or
 * after the caller's transaction rolled back).
 */
public interface PaymentGateway {

  /** Creates the gateway's customer for a Barkito account and returns its id. */
  String createCustomer(UUID customerId);

  /** Starts saving a card for later off-session payments. */
  CardSetup startCardSetup(String gatewayCustomerId);

  /**
   * The payment method of a confirmed card setup.
   *
   * @throws CardSetupRefusedException when the setup did not succeed or belongs to another customer
   */
  String confirmedPaymentMethod(String setupId, String gatewayCustomerId);

  CardSummary describe(String paymentMethodId);

  /** Detaches a payment method from its customer, so it can no longer be charged. */
  void detach(String paymentMethodId);

  /**
   * US-17: authorises a trip's deposit on the saved card, off-session, to be captured later.
   *
   * @return the gateway's reference of the authorisation
   * @throws DepositDeclinedException when the card declines
   * @throws PaymentGatewayException when the gateway fails
   */
  String authoriseDeposit(
      String gatewayCustomerId, String paymentMethodId, int cents, String idempotencyKey);

  /**
   * Captures part or all of an authorisation; the rest of it is released.
   *
   * @throws PaymentGatewayException when the capture fails, for instance after it expired
   */
  void capture(String reference, int cents, String idempotencyKey);

  /** Releases a whole authorisation without capturing any of it. */
  void cancelAuthorisation(String reference, String idempotencyKey);

  /**
   * Charges the saved card at once, off-session.
   *
   * @return the gateway's reference of the charge
   * @throws ChargeDeclinedException when the card declines, so no money moved
   * @throws PaymentGatewayException when the gateway fails, so the charge may have gone through
   */
  String charge(String gatewayCustomerId, String paymentMethodId, int cents, String idempotencyKey);
}
