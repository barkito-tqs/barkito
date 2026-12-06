package pt.ua.tqs.barkito.bdd;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Component;
import pt.ua.tqs.barkito.accounts.models.EndUserProfile;
import pt.ua.tqs.barkito.accounts.models.Role;

/**
 * Signs real dev tokens, so the scenarios go through the dev decoder and the realm roles converter
 * like a request from the web UI.
 */
@Component
public class DevTokens {

  private static final String ISSUER = "barkito-dev";
  private static final Duration LIFETIME = Duration.ofHours(1);
  private static final LocalDate BIRTH_DATE = LocalDate.of(1990, 1, 1);

  private final JwtEncoder encoder;

  public DevTokens(@Value("${barkito.dev.jwt-secret}") String secret) {
    var key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    this.encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
  }

  /** The profile that the token of an end user with this subject carries. */
  public static EndUserProfile profileOf(String subject) {
    return new EndUserProfile(subject, "Dev " + subject, subject + "@barkito.test", BIRTH_DATE);
  }

  /** The value of an Authorization header for a user with the given role. */
  public String bearer(Role role) {
    return bearer(role, "dev-" + role.name().toLowerCase(Locale.ROOT));
  }

  /** The same for a given subject, so a scenario can act as a user of its own. */
  public String bearer(Role role, String subject) {
    return sign(role, subject, role == Role.END_USER ? profileOf(subject) : null, true);
  }

  /** The token of an end user whose profile is the given one, claim for claim. */
  public String bearer(EndUserProfile profile) {
    return sign(Role.END_USER, profile.idpSubject(), profile, true);
  }

  /** The token of an end user whose identity provider did not send a birth date. */
  public String bearerWithoutBirthDate(String subject) {
    return sign(Role.END_USER, subject, profileOf(subject), false);
  }

  private String sign(Role role, String subject, EndUserProfile profile, boolean withBirthDate) {
    Instant now = Instant.now();
    JwtClaimsSet.Builder claims =
        JwtClaimsSet.builder()
            .issuer(ISSUER)
            .subject(subject)
            .issuedAt(now)
            .expiresAt(now.plus(LIFETIME))
            .claim("realm_access", Map.of("roles", List.of(role.name())));
    if (profile != null) {
      claims.claim("name", profile.name()).claim("email", profile.email());
      if (withBirthDate) {
        claims.claim("birthdate", profile.birthDate().toString());
      }
    }
    JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
    return "Bearer "
        + encoder.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
  }
}
