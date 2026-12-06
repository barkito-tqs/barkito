package pt.ua.tqs.barkito.accounts.adapter.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/**
 * Trusts the tokens of Keycloak (D7): RS256, with the keys read from the JWKS endpoint and the
 * public {@code iss} checked on every token. It does not use the issuer's discovery document,
 * because the browser-facing address of Keycloak does not resolve from inside the backend's
 * container, so the JWKS address is configured on its own.
 *
 * <p>Outside {@code dev} both properties are mandatory: without them startup fails. In {@code dev}
 * they are optional, since the dev issuer alone is enough for running the backend from the IDE.
 */
@Configuration
class KeycloakJwtConfig {

  private static final String ISSUER = "barkito.security.keycloak.issuer";
  private static final String JWK_SET_URI = "barkito.security.keycloak.jwk-set-uri";

  @Bean
  @Profile("!dev")
  TrustedIssuer keycloakIssuer(
      @Value("${" + ISSUER + "}") String issuer,
      @Value("${" + JWK_SET_URI + "}") String jwkSetUri) {
    return trust(issuer, jwkSetUri);
  }

  @Bean
  @Profile("dev")
  @ConditionalOnProperty({ISSUER, JWK_SET_URI})
  TrustedIssuer devKeycloakIssuer(
      @Value("${" + ISSUER + "}") String issuer,
      @Value("${" + JWK_SET_URI + "}") String jwkSetUri) {
    return trust(issuer, jwkSetUri);
  }

  private static TrustedIssuer trust(String issuer, String jwkSetUri) {
    NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(jwkSetUri).build();
    decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(issuer));
    return new TrustedIssuer(issuer, decoder);
  }
}
