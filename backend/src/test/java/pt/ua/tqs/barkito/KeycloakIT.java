package pt.ua.tqs.barkito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.JWTParser;
import dasniko.testcontainers.keycloak.KeycloakContainer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.ParseException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.representations.idm.ClientRepresentation;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;

/**
 * The sign-in path end to end: the real Keycloak 26.8.2 starts with the committed realm, and the
 * backend trusts its issuer and keys, as the Compose stack and the deploy configure it. The tokens
 * are real: the web client has direct grants off in the realm, so the test turns them on in the
 * container only, never in the committed file. The application runs in a profile that is not {@code
 * dev}, so it has neither the {@code barkito-dev} issuer nor the sample data seeders: only the
 * Keycloak path is exercised, as in a deploy. The Stripe key and the dev signing secret are
 * placeholders, because the application and the shared token helper need a value, and this test
 * never calls Stripe nor signs a token.
 */
@ActiveProfiles("keycloak-it")
@TestPropertySource(
    properties = {
      "barkito.stripe.secret-key=sk_test_not_used_by_this_test",
      "barkito.dev.jwt-secret=not-used-by-this-test-but-the-test-token-helper-needs-one"
    })
class KeycloakIT extends ApiIntegrationTest {

  private static final String REALM = "barkito";
  private static final String WEB_CLIENT = "barkito-web";
  private static final Path COMMITTED_REALM = Path.of("../keycloak/barkito-realm.json");
  private static final Path TEST_CLASSES = Path.of("target/test-classes");
  private static final String REALM_FILE = "barkito-realm.json";
  private static final String ANA_SUBJECT = "92d0b955-6ff9-4b4e-b3de-84cd90a0fa73";
  private static final String MINOR_SUBJECT = "cb39b149-a1b7-4766-94e9-4b005fac57fd";

  /**
   * The realm file's staff password placeholder. keycloak-config-cli resolves it from the
   * environment in the Compose stack (BRK-1299); this test imports the file directly, so it
   * resolves it when copying the file. That keycloak-config-cli itself accepts the file is covered
   * by the E2E job's staff sign-ins and by the deploy, not here.
   */
  private static final String STAFF_PASSWORD_PLACEHOLDER = "$(env:BARKITO_STAFF_PASSWORD)";

  /** What the realm file's staff password placeholders resolve to here. */
  private static final String STAFF_PASSWORD = "staff-password-of-this-test";

  private static final String END_USER_ENDPOINT = "/api/v1/payment-method";

  private static final KeycloakContainer KEYCLOAK = startKeycloak();

  static {
    enableDirectGrantsOfTheWebClient();
  }

  @Autowired private JdbcTemplate jdbc;

  @DynamicPropertySource
  static void keycloak(DynamicPropertyRegistry registry) {
    String realmUrl = KEYCLOAK.getAuthServerUrl() + "/realms/" + REALM;
    registry.add("barkito.security.keycloak.issuer", () -> realmUrl);
    registry.add(
        "barkito.security.keycloak.jwk-set-uri", () -> realmUrl + "/protocol/openid-connect/certs");
  }

  @AfterEach
  void removeTheEndUserProfile() {
    jdbc.update("delete from customer where idp_subject = ?", MINOR_SUBJECT);
  }

  @Test
  @Requirement("BRK-47")
  void theFirstRequestOfAKeycloakEndUserCreatesTheProfileFromTheToken() {
    anonymous()
        .header(HttpHeaders.AUTHORIZATION, bearer("user-minor"))
        .get(END_USER_ENDPOINT)
        .then()
        .statusCode(200);

    Map<String, Object> profile =
        jdbc.queryForMap(
            "select name, email, birth_date from customer where idp_subject = ?", MINOR_SUBJECT);
    assertThat(profile.get("name")).isEqualTo("Miguel Costa");
    assertThat(profile.get("email")).isEqualTo("user-minor@barkito.test");
    assertThat(profile.get("birth_date").toString()).isEqualTo("2009-12-31");
  }

  /**
   * Ana Silva's account is not used for a request: the integration tests share one database, where
   * the sample data of the dev profile may have given her a card and a trip. Her token is read.
   */
  @Test
  @Requirement("BRK-47")
  void theTokenOfAnaSilvaCarriesTheClaimsTheProfileIsBuiltFrom() throws ParseException {
    JWTClaimsSet claims = JWTParser.parse(token("user")).getJWTClaimsSet();

    assertThat(claims.getSubject()).isEqualTo(ANA_SUBJECT);
    assertThat(claims.getStringClaim("name")).isEqualTo("Ana Silva");
    assertThat(claims.getStringClaim("email")).isEqualTo("user@barkito.test");
    assertThat(claims.getStringClaim("birthdate")).isEqualTo("1990-05-15");
    assertThat(claims.getJSONObjectClaim("realm_access").get("roles").toString())
        .contains("END_USER");
  }

  @Test
  @Requirement("BRK-41")
  void theOperatorHasNoEndUserRoleAndCreatesNoProfile() throws ParseException {
    String operatorToken = token("operator", STAFF_PASSWORD);

    @SuppressWarnings("unchecked")
    Map<String, List<String>> realmAccess =
        (Map<String, List<String>>)
            JWTParser.parse(operatorToken).getJWTClaimsSet().getClaim("realm_access");
    assertThat(realmAccess.get("roles")).contains("OPERATOR").doesNotContain("END_USER");

    int customersBefore = count("select count(*) from customer");
    anonymous()
        .header(HttpHeaders.AUTHORIZATION, "Bearer " + operatorToken)
        .get(END_USER_ENDPOINT)
        .then()
        .statusCode(403);
    assertThat(count("select count(*) from customer")).isEqualTo(customersBefore);
  }

  /**
   * The realm is public on the deployment: no staff user may keep a password from the repository.
   */
  @Test
  void theStaffUsersTakeTheirPasswordFromTheEnvironmentNotFromTheRealmFile() {
    for (String staff :
        List.of("operator", "technician", "technician-rui", "client-manager", "admin")) {
      assertThat(token(staff, STAFF_PASSWORD)).isNotBlank();
      assertThatThrownBy(() -> token(staff, "barkito-" + staff))
          .isInstanceOf(RuntimeException.class);
    }
  }

  @Test
  @Requirement("BRK-47")
  void aRequestWithoutATokenIsRefused() {
    anonymous().get(END_USER_ENDPOINT).then().statusCode(401);
  }

  private int count(String sql) {
    return jdbc.queryForObject(sql, Integer.class);
  }

  private static String bearer(String username) {
    return "Bearer " + token(username);
  }

  /**
   * A real access token of an end user of the realm, by the password of the realm file
   * (barkito-USERNAME).
   */
  private static String token(String username) {
    return token(username, "barkito-" + username);
  }

  private static String token(String username, String password) {
    return KEYCLOAK.getAccessToken(REALM, WEB_CLIENT, username, password);
  }

  /**
   * The library imports a realm file from the test classpath, so the committed realm is copied
   * there first, with its staff password placeholders resolved as keycloak-config-cli does: the
   * test imports the very file the Compose stack applies.
   */
  @SuppressWarnings("resource")
  private static KeycloakContainer startKeycloak() {
    try {
      String realm = Files.readString(COMMITTED_REALM);
      Files.writeString(
          TEST_CLASSES.resolve(REALM_FILE),
          realm.replace(STAFF_PASSWORD_PLACEHOLDER, STAFF_PASSWORD));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    KeycloakContainer keycloak =
        new KeycloakContainer("quay.io/keycloak/keycloak:26.8.2").withRealmImportFile(REALM_FILE);
    keycloak.start();
    return keycloak;
  }

  private static void enableDirectGrantsOfTheWebClient() {
    try (Keycloak admin = KEYCLOAK.getKeycloakAdminClient()) {
      var clients = admin.realm(REALM).clients();
      ClientRepresentation web = clients.findByClientId(WEB_CLIENT).getFirst();
      web.setDirectAccessGrantsEnabled(true);
      clients.get(web.getId()).update(web);
    }
  }
}
