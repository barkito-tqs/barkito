package pt.ua.tqs.barkito.accounts.adapter.security;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.JwtDecoder;

/** Two trusted issuers with the same {@code iss} would silently shadow each other. */
class SecurityConfigTest {

  @Test
  void aDuplicateIssuerFailsAtStartup() {
    JwtDecoder decoder = mock(JwtDecoder.class);
    List<TrustedIssuer> issuers =
        List.of(
            new TrustedIssuer("http://keycloak.test/auth/realms/barkito", decoder),
            new TrustedIssuer("http://keycloak.test/auth/realms/barkito", decoder));

    assertThatThrownBy(() -> SecurityConfig.issuerResolver(issuers))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("http://keycloak.test/auth/realms/barkito");
  }
}
