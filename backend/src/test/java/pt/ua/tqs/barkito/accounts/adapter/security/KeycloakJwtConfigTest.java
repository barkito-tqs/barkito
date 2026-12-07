package pt.ua.tqs.barkito.accounts.adapter.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.context.PropertyPlaceholderAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class KeycloakJwtConfigTest {

  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withConfiguration(AutoConfigurations.of(PropertyPlaceholderAutoConfiguration.class))
          .withUserConfiguration(KeycloakJwtConfig.class);

  private static final String ISSUER_PROPERTY = "barkito.security.keycloak.issuer=http://kc/realm";
  private static final String JWKS_PROPERTY =
      "barkito.security.keycloak.jwk-set-uri=http://kc/jwks";

  @Test
  void theKeycloakIssuerIsTrustedWhenBothPropertiesAreSet() {
    runner
        .withPropertyValues(ISSUER_PROPERTY, JWKS_PROPERTY)
        .run(
            context ->
                assertThat(context.getBeansOfType(TrustedIssuer.class).values())
                    .extracting(TrustedIssuer::issuer)
                    .containsExactly("http://kc/realm"));
  }

  @Test
  void startupFailsOutsideDevWithoutTheIssuer() {
    runner
        .withPropertyValues(JWKS_PROPERTY)
        .run(
            context ->
                assertThat(context.getStartupFailure())
                    .isNotNull()
                    .rootCause()
                    .hasMessageContaining("barkito.security.keycloak.issuer"));
  }

  @Test
  void startupFailsOutsideDevWithoutTheJwkSetUri() {
    runner
        .withPropertyValues(ISSUER_PROPERTY)
        .run(
            context ->
                assertThat(context.getStartupFailure())
                    .isNotNull()
                    .rootCause()
                    .hasMessageContaining("barkito.security.keycloak.jwk-set-uri"));
  }

  @Test
  void startupFailsOutsideDevWithNoKeycloakProperties() {
    runner.run(context -> assertThat(context.getStartupFailure()).isNotNull());
  }

  @Test
  void theDevProfileStartsWithoutTheKeycloakProperties() {
    runner
        .withPropertyValues("spring.profiles.active=dev")
        .run(
            context -> {
              assertThat(context).hasNotFailed();
              assertThat(List.copyOf(context.getBeansOfType(TrustedIssuer.class).values()))
                  .isEmpty();
            });
  }

  @Test
  void theDevProfileTrustsKeycloakWhenThePropertiesAreSet() {
    runner
        .withPropertyValues("spring.profiles.active=dev", ISSUER_PROPERTY, JWKS_PROPERTY)
        .run(context -> assertThat(context.getBeansOfType(TrustedIssuer.class)).hasSize(1));
  }
}
