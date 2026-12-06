package pt.ua.tqs.barkito.accounts.adapter.security;

import java.nio.charset.StandardCharsets;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/**
 * Trusts the issuer {@code barkito-dev}: HS256 tokens signed with the shared secret {@code
 * barkito.dev.jwt-secret}. Only the {@code dev} profile has it (D7); every other profile trusts
 * Keycloak alone.
 */
@Configuration
@Profile("dev")
class DevJwtConfig {

  private static final Logger LOG = LoggerFactory.getLogger(DevJwtConfig.class);

  /** HS256 needs a key of at least 256 bits. */
  static final int MIN_SECRET_BYTES = 32;

  private static final String HMAC_SHA256 = "HmacSHA256";

  static final String ISSUER = "barkito-dev";

  @Bean
  TrustedIssuer devIssuer(@Value("${barkito.dev.jwt-secret}") String secret) {
    return new TrustedIssuer(ISSUER, devJwtDecoder(secret));
  }

  JwtDecoder devJwtDecoder(@Value("${barkito.dev.jwt-secret}") String secret) {
    byte[] key = secret.getBytes(StandardCharsets.UTF_8);
    if (key.length < MIN_SECRET_BYTES) {
      throw new IllegalStateException(
          "barkito.dev.jwt-secret must be at least " + MIN_SECRET_BYTES + " bytes");
    }
    LOG.warn(
        "Shared-secret JWT decoder active: every holder of a token signed with "
            + "barkito.dev.jwt-secret is trusted. Only for the dev profile.");
    return NimbusJwtDecoder.withSecretKey(new SecretKeySpec(key, HMAC_SHA256))
        .macAlgorithm(MacAlgorithm.HS256)
        .build();
  }
}
