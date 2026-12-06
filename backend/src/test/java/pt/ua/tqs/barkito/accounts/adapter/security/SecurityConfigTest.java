package pt.ua.tqs.barkito.accounts.adapter.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

/**
 * Tokens are validated by the decoder of their own issuer, and two trusted issuers with the same
 * {@code iss} would silently shadow each other.
 */
class SecurityConfigTest {

  private static final String UNTRUSTED_ISSUER = "http://elsewhere.test/auth/realms/barkito";

  @Test
  void aTokenIsDecodedByTheDecoderOfItsIssuer() {
    String token = IssuerTestTokens.devToken(IssuerTestTokens.DEV_ISSUER, "OPERATOR");
    Jwt decoded =
        Jwt.withTokenValue(token)
            .header("alg", "HS256")
            .issuer(IssuerTestTokens.DEV_ISSUER)
            .issuedAt(Instant.EPOCH)
            .build();
    JwtDecoder devDecoder = mock(JwtDecoder.class);
    when(devDecoder.decode(token)).thenReturn(decoded);
    JwtDecoder issuerDecoder =
        SecurityConfig.issuerDecoder(
            List.of(
                new TrustedIssuer(IssuerTestTokens.KEYCLOAK_ISSUER, mock(JwtDecoder.class)),
                new TrustedIssuer(IssuerTestTokens.DEV_ISSUER, devDecoder)));

    assertThat(issuerDecoder.decode(token)).isSameAs(decoded);
  }

  @Test
  void aTokenFromAnotherIssuerIsRefused() {
    JwtDecoder issuerDecoder =
        SecurityConfig.issuerDecoder(
            List.of(new TrustedIssuer(IssuerTestTokens.DEV_ISSUER, mock(JwtDecoder.class))));
    String token = IssuerTestTokens.devToken(UNTRUSTED_ISSUER, "OPERATOR");

    assertThatThrownBy(() -> issuerDecoder.decode(token)).isInstanceOf(BadJwtException.class);
    assertThatThrownBy(() -> issuerDecoder.decode("banana")).isInstanceOf(BadJwtException.class);
  }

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
