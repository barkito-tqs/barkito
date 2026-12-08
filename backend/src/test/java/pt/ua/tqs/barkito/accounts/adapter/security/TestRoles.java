package pt.ua.tqs.barkito.accounts.adapter.security;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import pt.ua.tqs.barkito.accounts.models.Role;

/**
 * Authenticates a MockMvc request as a user with one role, skipping the token decoder. The token
 * carries the profile claims of an end user, so end-user endpoints can read it.
 */
public final class TestRoles {

  private TestRoles() {}

  public static RequestPostProcessor as(Role role) {
    return jwt()
        .jwt(TestRoles::withProfile)
        .authorities(new SimpleGrantedAuthority("ROLE_" + role.name()));
  }

  /** As {@link #as(Role)}, for a user whose token has this subject. */
  public static RequestPostProcessor as(Role role, String subject) {
    return jwt()
        .jwt(token -> withProfile(token.subject(subject)))
        .authorities(new SimpleGrantedAuthority("ROLE_" + role.name()));
  }

  private static Jwt.Builder withProfile(Jwt.Builder token) {
    return token
        .claim("name", "Test User")
        .claim("email", "user@barkito.test")
        .claim("birthdate", "1990-01-01");
  }
}
