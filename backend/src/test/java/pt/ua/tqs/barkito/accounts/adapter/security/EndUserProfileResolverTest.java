package pt.ua.tqs.barkito.accounts.adapter.security;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import pt.ua.tqs.barkito.accounts.application.CustomerService;
import pt.ua.tqs.barkito.accounts.models.EndUserProfile;
import pt.ua.tqs.barkito.accounts.models.Role;

/** The end user's profile comes from the token and is registered on the first request. */
@WebMvcTest(EndUserProfileResolverTest.ProbeController.class)
@Import({SecuredWebMvcTestConfig.class, EndUserProfileResolverTest.ProbeController.class})
@Requirement("BRK-47")
class EndUserProfileResolverTest {

  private static final String PATH = "/api/v1/payment-method";

  @Autowired private MockMvc mockMvc;

  @MockitoBean private CustomerService customers;

  @RestController
  static class ProbeController {
    @GetMapping(PATH)
    EndUserProfile profile(EndUserProfile profile) {
      return profile;
    }
  }

  private static RequestPostProcessor endUserToken(String birthdate) {
    return jwt()
        .jwt(
            token -> {
              token
                  .subject("92d0b955-6ff9-4b4e-b3de-84cd90a0fa73")
                  .claim("name", "Ana Silva")
                  .claim("email", "ana@barkito.test");
              if (birthdate != null) {
                token.claim("birthdate", birthdate);
              }
            })
        .authorities(new SimpleGrantedAuthority("ROLE_" + Role.END_USER.name()));
  }

  @Test
  void validClaimsBecomeTheProfileAndTheAccountIsRegistered() throws Exception {
    mockMvc
        .perform(get(PATH).with(endUserToken("1990-05-15")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.idpSubject").value("92d0b955-6ff9-4b4e-b3de-84cd90a0fa73"))
        .andExpect(jsonPath("$.name").value("Ana Silva"))
        .andExpect(jsonPath("$.email").value("ana@barkito.test"))
        .andExpect(jsonPath("$.birthDate").value("1990-05-15"));

    verify(customers)
        .findOrRegister(
            new EndUserProfile(
                "92d0b955-6ff9-4b4e-b3de-84cd90a0fa73",
                "Ana Silva",
                "ana@barkito.test",
                LocalDate.of(1990, 5, 15)));
  }

  @Test
  void aTokenWithoutBirthdateIsForbiddenAndRegistersNothing() throws Exception {
    mockMvc
        .perform(get(PATH).with(endUserToken(null)))
        .andExpect(status().isForbidden())
        .andExpect(
            jsonPath("$.detail").value("The token has no valid birthdate claim (yyyy-MM-dd)."));

    verifyNoInteractions(customers);
  }

  @Test
  void aTokenWithAnInvalidBirthdateIsForbiddenAndRegistersNothing() throws Exception {
    mockMvc
        .perform(get(PATH).with(endUserToken("15/05/1990")))
        .andExpect(status().isForbidden())
        .andExpect(
            jsonPath("$.detail").value("The token has no valid birthdate claim (yyyy-MM-dd)."));

    verifyNoInteractions(customers);
  }

  @Test
  void aBirthdateThatIsNotARealDayIsForbidden() throws Exception {
    mockMvc.perform(get(PATH).with(endUserToken("1990-02-30"))).andExpect(status().isForbidden());

    verifyNoInteractions(customers);
  }

  @Test
  void aTokenWithoutNameIsForbiddenAndRegistersNothing() throws Exception {
    mockMvc
        .perform(get(PATH).with(tokenWithout("name")))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.detail").value("The token has no name claim."));

    verifyNoInteractions(customers);
  }

  @Test
  void aTokenWithoutEmailIsForbiddenAndRegistersNothing() throws Exception {
    mockMvc
        .perform(get(PATH).with(tokenWithout("email")))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.detail").value("The token has no email claim."));

    verifyNoInteractions(customers);
  }

  private static RequestPostProcessor tokenWithout(String missingClaim) {
    return jwt()
        .jwt(
            token -> {
              token
                  .subject("92d0b955-6ff9-4b4e-b3de-84cd90a0fa73")
                  .claim("birthdate", "1990-05-15");
              if (!"name".equals(missingClaim)) {
                token.claim("name", "Ana Silva");
              }
              if (!"email".equals(missingClaim)) {
                token.claim("email", "ana@barkito.test");
              }
            })
        .authorities(new SimpleGrantedAuthority("ROLE_" + Role.END_USER.name()));
  }
}
