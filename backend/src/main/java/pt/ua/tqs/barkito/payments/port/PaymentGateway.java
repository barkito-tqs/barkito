package pt.ua.tqs.barkito.payments.port;

import java.util.UUID;
import pt.ua.tqs.barkito.payments.models.CardSetup;
import pt.ua.tqs.barkito.payments.models.CardSetupRefusedException;
import pt.ua.tqs.barkito.payments.models.CardSummary;

/** The payment provider that holds the end users' cards (US-16). */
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
}
