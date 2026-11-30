package pt.ua.tqs.barkito.payments.adapter;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import pt.ua.tqs.barkito.payments.adapter.fake.FakePaymentGateway;
import pt.ua.tqs.barkito.payments.adapter.stripe.StripePaymentGateway;
import pt.ua.tqs.barkito.payments.port.PaymentGateway;

/**
 * Chooses the payment gateway: Stripe when {@code barkito.stripe.secret-key} is set, the in-memory
 * fake only in the dev profile. Any other environment without a key fails at startup, so that a
 * deployment that forgets the key cannot accept fake cards (BR2).
 */
@Configuration
class PaymentGatewayConfig {

  private static final Logger LOG = LoggerFactory.getLogger(PaymentGatewayConfig.class);

  static final String DEV_PROFILE = "dev";

  @Bean
  PaymentGateway paymentGateway(
      @Value("${barkito.stripe.secret-key:}") String secretKey, Environment environment) {
    if (!secretKey.isBlank()) {
      return new StripePaymentGateway(secretKey);
    }
    if (environment.acceptsProfiles(Profiles.of(DEV_PROFILE))) {
      LOG.warn(
          "No Stripe secret key: the fake payment gateway accepts every card setup. "
              + "Never use it in a deployed environment.");
      return new FakePaymentGateway();
    }
    throw new IllegalStateException(
        "barkito.stripe.secret-key (STRIPE_SECRET_KEY) must be set outside the dev profile");
  }
}
