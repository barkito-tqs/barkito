package pt.ua.tqs.barkito.accounts.adapter.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static pt.ua.tqs.barkito.accounts.adapter.security.IssuerTestTokens.DEV_ISSUER;
import static pt.ua.tqs.barkito.accounts.adapter.security.IssuerTestTokens.KEYCLOAK_ISSUER;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import pt.ua.tqs.barkito.fleet.application.DockService;
import pt.ua.tqs.barkito.fleet.controller.DockController;

/** Outside {@code dev} only the Keycloak issuer is trusted. */
@WebMvcTest(DockController.class)
@Import({SecurityConfig.class, KeycloakJwtConfig.class, DevJwtConfig.class})
@ActiveProfiles("demo")
@Requirement("BRK-47")
class IssuerValidationTest {

  private static final String DOCKS = "/api/v1/docks";

  @Autowired private MockMvc mockMvc;

  @MockitoBean private DockService dockService;

  @DynamicPropertySource
  static void keycloak(DynamicPropertyRegistry registry) {
    registry.add("barkito.security.keycloak.issuer", () -> KEYCLOAK_ISSUER);
    registry.add("barkito.security.keycloak.jwk-set-uri", IssuerTestTokens::jwkSetUri);
    registry.add("barkito.dev.jwt-secret", () -> IssuerTestTokens.DEV_SECRET);
  }

  private static String bearer(String token) {
    return "Bearer " + token;
  }

  @Test
  void aKeycloakTokenIsAccepted() throws Exception {
    String token = IssuerTestTokens.keycloakToken(KEYCLOAK_ISSUER, "OPERATOR");

    mockMvc
        .perform(get(DOCKS).header(HttpHeaders.AUTHORIZATION, bearer(token)))
        .andExpect(status().isOk());
  }

  @Test
  @Requirement("BRK-41")
  void aKeycloakTokenWithoutTheRoleIsForbidden() throws Exception {
    String token = IssuerTestTokens.keycloakToken(KEYCLOAK_ISSUER, "END_USER");

    mockMvc
        .perform(get(DOCKS).header(HttpHeaders.AUTHORIZATION, bearer(token)))
        .andExpect(status().isForbidden());
  }

  @Test
  void aTokenOfAnUnknownIssuerIsRefusedWith401() throws Exception {
    String token = IssuerTestTokens.keycloakToken("http://evil.test/realms/barkito", "OPERATOR");

    mockMvc
        .perform(get(DOCKS).header(HttpHeaders.AUTHORIZATION, bearer(token)))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void aTokenWithoutAnIssuerIsRefusedWith401() throws Exception {
    String token = IssuerTestTokens.keycloakToken(null, "OPERATOR");

    mockMvc
        .perform(get(DOCKS).header(HttpHeaders.AUTHORIZATION, bearer(token)))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void aDevTokenIsRefusedWith401OutsideDev() throws Exception {
    String token = IssuerTestTokens.devToken(DEV_ISSUER, "OPERATOR");

    mockMvc
        .perform(get(DOCKS).header(HttpHeaders.AUTHORIZATION, bearer(token)))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void aTokenOfTheKeycloakIssuerSignedWithTheDevSecretIsRefusedWith401() throws Exception {
    String token = IssuerTestTokens.devToken(KEYCLOAK_ISSUER, "OPERATOR");

    mockMvc
        .perform(get(DOCKS).header(HttpHeaders.AUTHORIZATION, bearer(token)))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void aRequestWithoutATokenIsRefusedWith401() throws Exception {
    mockMvc.perform(get(DOCKS)).andExpect(status().isUnauthorized());
  }
}
