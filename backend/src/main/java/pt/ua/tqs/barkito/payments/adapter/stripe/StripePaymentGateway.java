package pt.ua.tqs.barkito.payments.adapter.stripe;

import com.stripe.StripeClient;
import com.stripe.exception.InvalidRequestException;
import com.stripe.exception.StripeException;
import com.stripe.model.PaymentMethod;
import com.stripe.model.SetupIntent;
import com.stripe.param.CustomerCreateParams;
import com.stripe.param.SetupIntentCreateParams;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;
import pt.ua.tqs.barkito.payments.models.CardSetup;
import pt.ua.tqs.barkito.payments.models.CardSetupRefusedException;
import pt.ua.tqs.barkito.payments.models.CardSummary;
import pt.ua.tqs.barkito.payments.models.PaymentGatewayException;
import pt.ua.tqs.barkito.payments.models.SetupMode;
import pt.ua.tqs.barkito.payments.port.PaymentGateway;

/**
 * The payment gateway on Stripe, used when {@code barkito.stripe.secret-key} is set (a test-mode
 * key in development). Cards are saved with a SetupIntent for off-session use, so that deposits
 * (US-17) and hold fees (US-19) can be charged later.
 */
@Component
@ConditionalOnExpression("!'${barkito.stripe.secret-key:}'.isBlank()")
public class StripePaymentGateway implements PaymentGateway {

  private static final String SUCCEEDED = "succeeded";
  private static final String BARKITO_CUSTOMER_ID = "barkito_customer_id";

  private final StripeClient stripe;

  public StripePaymentGateway(@Value("${barkito.stripe.secret-key}") String secretKey) {
    this.stripe = new StripeClient(secretKey);
  }

  @Override
  public String createCustomer(UUID customerId) {
    CustomerCreateParams params =
        CustomerCreateParams.builder()
            .putMetadata(BARKITO_CUSTOMER_ID, customerId.toString())
            .build();
    return call(() -> stripe.v1().customers().create(params).getId());
  }

  @Override
  public CardSetup startCardSetup(String gatewayCustomerId) {
    SetupIntentCreateParams params =
        SetupIntentCreateParams.builder()
            .setCustomer(gatewayCustomerId)
            .setUsage(SetupIntentCreateParams.Usage.OFF_SESSION)
            .addAllowedPaymentMethodType(SetupIntentCreateParams.AllowedPaymentMethodType.CARD)
            .build();
    SetupIntent intent = call(() -> stripe.v1().setupIntents().create(params));
    return new CardSetup(intent.getId(), intent.getClientSecret(), SetupMode.STRIPE);
  }

  @Override
  public String confirmedPaymentMethod(String setupId, String gatewayCustomerId) {
    SetupIntent intent;
    try {
      intent = stripe.v1().setupIntents().retrieve(setupId);
    } catch (InvalidRequestException e) {
      throw new CardSetupRefusedException("This card setup does not exist.");
    } catch (StripeException e) {
      throw unavailable(e);
    }
    if (!gatewayCustomerId.equals(intent.getCustomer())) {
      throw new CardSetupRefusedException("This card setup belongs to another user.");
    }
    if (!SUCCEEDED.equals(intent.getStatus()) || intent.getPaymentMethod() == null) {
      throw new CardSetupRefusedException(
          "The card setup has not succeeded (" + intent.getStatus() + ").");
    }
    return intent.getPaymentMethod();
  }

  @Override
  public CardSummary describe(String paymentMethodId) {
    PaymentMethod.Card card =
        call(() -> stripe.v1().paymentMethods().retrieve(paymentMethodId)).getCard();
    return new CardSummary(
        card.getBrand(),
        card.getLast4(),
        card.getExpMonth().intValue(),
        card.getExpYear().intValue());
  }

  @Override
  public void detach(String paymentMethodId) {
    call(() -> stripe.v1().paymentMethods().detach(paymentMethodId));
  }

  private static <T> T call(StripeCall<T> call) {
    try {
      return call.run();
    } catch (StripeException e) {
      throw unavailable(e);
    }
  }

  private static PaymentGatewayException unavailable(StripeException e) {
    return new PaymentGatewayException("Stripe failed: " + e.getMessage(), e);
  }

  @FunctionalInterface
  private interface StripeCall<T> {
    T run() throws StripeException;
  }
}
