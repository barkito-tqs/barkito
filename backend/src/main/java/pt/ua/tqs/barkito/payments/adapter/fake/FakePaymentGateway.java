package pt.ua.tqs.barkito.payments.adapter.fake;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import pt.ua.tqs.barkito.payments.models.CardSetup;
import pt.ua.tqs.barkito.payments.models.CardSetupRefusedException;
import pt.ua.tqs.barkito.payments.models.CardSummary;
import pt.ua.tqs.barkito.payments.models.DepositDeclinedException;
import pt.ua.tqs.barkito.payments.models.PaymentGatewayException;
import pt.ua.tqs.barkito.payments.models.SetupMode;
import pt.ua.tqs.barkito.payments.port.PaymentGateway;

/**
 * A payment gateway in memory, used in the dev profile when no Stripe secret key is configured
 * (local development, CI and tests). Every card setup succeeds as soon as it is sent back, with a
 * Visa test card. Deposits and charges succeed, except on {@link #DECLINING_PAYMENT_METHOD}, and
 * captures and releases do nothing.
 */
public class FakePaymentGateway implements PaymentGateway {

  /** Stripe's Visa test card; any future expiry is accepted, so the fake uses a distant one. */
  static final int TEST_CARD_EXPIRY_MONTH = 12;

  static final int TEST_CARD_EXPIRY_YEAR = 2034;

  static final CardSummary TEST_CARD =
      new CardSummary("visa", "4242", TEST_CARD_EXPIRY_MONTH, TEST_CARD_EXPIRY_YEAR);

  /** The payment method whose deposits and charges the fake declines. */
  public static final String DECLINING_PAYMENT_METHOD = "pm_fake_decline";

  private static final String PAYMENT_PREFIX = "pi_fake_";

  private final AtomicInteger sequence = new AtomicInteger();
  private final Map<String, String> setupOwners = new ConcurrentHashMap<>();

  @Override
  public String createCustomer(UUID customerId) {
    return "cus_fake_" + sequence.incrementAndGet();
  }

  @Override
  public CardSetup startCardSetup(String gatewayCustomerId) {
    String id = "seti_fake_" + sequence.incrementAndGet();
    setupOwners.put(id, gatewayCustomerId);
    return new CardSetup(id, id + "_secret", SetupMode.FAKE);
  }

  @Override
  public String confirmedPaymentMethod(String setupId, String gatewayCustomerId) {
    if (!gatewayCustomerId.equals(setupOwners.remove(setupId))) {
      throw new CardSetupRefusedException("This card setup is unknown or belongs to another user.");
    }
    return "pm_fake_" + sequence.incrementAndGet();
  }

  @Override
  public CardSummary describe(String paymentMethodId) {
    return TEST_CARD;
  }

  @Override
  public void detach(String paymentMethodId) {
    // Nothing to release: the fake keeps no cards.
  }

  @Override
  public String authoriseDeposit(
      String gatewayCustomerId, String paymentMethodId, int cents, String idempotencyKey) {
    if (DECLINING_PAYMENT_METHOD.equals(paymentMethodId)) {
      throw new DepositDeclinedException("Your card declined the deposit.");
    }
    return PAYMENT_PREFIX + sequence.incrementAndGet();
  }

  @Override
  public void capture(String reference, int cents, String idempotencyKey) {
    // Nothing to capture: the fake moves no money.
  }

  @Override
  public void cancelAuthorisation(String reference, String idempotencyKey) {
    // Nothing to release: the fake moves no money.
  }

  @Override
  public String charge(
      String gatewayCustomerId, String paymentMethodId, int cents, String idempotencyKey) {
    if (DECLINING_PAYMENT_METHOD.equals(paymentMethodId)) {
      throw new PaymentGatewayException("The card declined the charge.", null);
    }
    return PAYMENT_PREFIX + sequence.incrementAndGet();
  }
}
