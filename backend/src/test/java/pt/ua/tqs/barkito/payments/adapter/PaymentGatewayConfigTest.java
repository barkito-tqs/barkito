package pt.ua.tqs.barkito.payments.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import pt.ua.tqs.barkito.payments.adapter.fake.FakePaymentGateway;
import pt.ua.tqs.barkito.payments.adapter.stripe.StripePaymentGateway;
import pt.ua.tqs.barkito.payments.port.PaymentGateway;

class PaymentGatewayConfigTest {

  private final ApplicationContextRunner runner =
      new ApplicationContextRunner().withUserConfiguration(PaymentGatewayConfig.class);

  @Test
  void aSecretKeySelectsStripe() {
    runner
        .withPropertyValues("barkito.stripe.secret-key=sk_test_123")
        .run(
            context ->
                assertThat(context)
                    .getBean(PaymentGateway.class)
                    .isInstanceOf(StripePaymentGateway.class));
  }

  @Test
  void withoutAKeyTheDevProfileUsesTheFake() {
    runner
        .withPropertyValues("spring.profiles.active=" + PaymentGatewayConfig.DEV_PROFILE)
        .run(
            context ->
                assertThat(context)
                    .getBean(PaymentGateway.class)
                    .isInstanceOf(FakePaymentGateway.class));
  }

  @Test
  void withoutAKeyOutsideTheDevProfileStartupFails() {
    runner
        .withPropertyValues("spring.profiles.active=prod", "barkito.stripe.secret-key=")
        .run(
            context ->
                assertThat(context)
                    .hasFailed()
                    .getFailure()
                    .rootCause()
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("STRIPE_SECRET_KEY"));
  }
}
