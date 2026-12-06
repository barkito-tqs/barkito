package pt.ua.tqs.barkito.accounts.adapter.security;

import jakarta.servlet.DispatcherType;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationProvider;
import org.springframework.security.oauth2.server.resource.authentication.JwtIssuerAuthenticationManagerResolver;
import org.springframework.security.web.SecurityFilterChain;
import pt.ua.tqs.barkito.accounts.models.Role;

/**
 * Who may reach each endpoint (US-02). Every endpoint is granted to one role; anything without a
 * rule is refused. Every new endpoint needs a rule here and a row in the authorization matrix test.
 */
@Configuration
class SecurityConfig {

  @Bean
  SecurityFilterChain apiSecurityFilterChain(HttpSecurity http, List<TrustedIssuer> trustedIssuers)
      throws Exception {
    return http.csrf(AbstractHttpConfigurer::disable)
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(
            requests ->
                requests
                    .dispatcherTypeMatchers(DispatcherType.ERROR)
                    .permitAll()
                    .requestMatchers(
                        "/actuator/health/**",
                        "/v3/api-docs/**",
                        "/swagger-ui/**",
                        "/swagger-ui.html")
                    .permitAll()
                    .requestMatchers("/api/v1/boats/**")
                    .hasRole(Role.OPERATOR.name())
                    .requestMatchers(HttpMethod.GET, "/api/v1/docks/*/boats")
                    .hasRole(Role.END_USER.name())
                    // US-13: where the end user can end a trip
                    .requestMatchers(HttpMethod.GET, "/api/v1/docks/free-berths")
                    .hasRole(Role.END_USER.name())
                    // US-04: registering and reading docks; after the end-user rule above
                    .requestMatchers("/api/v1/docks/**")
                    .hasRole(Role.OPERATOR.name())
                    // US-10: the end user reserves a boat
                    .requestMatchers("/api/v1/reservations/**")
                    .hasRole(Role.END_USER.name())
                    // US-13: the end user's trip in progress
                    .requestMatchers("/api/v1/trips/**")
                    .hasRole(Role.END_USER.name())
                    // US-21: the operator follows the tickets
                    .requestMatchers("/api/v1/tickets/**")
                    .hasRole(Role.OPERATOR.name())
                    // US-16: the end user's saved card
                    .requestMatchers("/api/v1/payment-method/**")
                    .hasRole(Role.END_USER.name())
                    // US-39: the operator puts the Field Technicians in charge of docks
                    .requestMatchers("/api/v1/technicians/**")
                    .hasRole(Role.OPERATOR.name())
                    // US-22: a Field Technician works on their own tickets
                    .requestMatchers("/api/v1/technician/**")
                    .hasRole(Role.TECHNICIAN.name())
                    .anyRequest()
                    .denyAll())
        .oauth2ResourceServer(
            resourceServer ->
                resourceServer.authenticationManagerResolver(issuerResolver(trustedIssuers)))
        .build();
  }

  /**
   * Picks the validator by the {@code iss} of the token. The issuers in the map are the only ones
   * accepted; the resolver answers 401 for any other.
   */
  static JwtIssuerAuthenticationManagerResolver issuerResolver(List<TrustedIssuer> trustedIssuers) {
    Map<String, AuthenticationManager> managers = new HashMap<>();
    for (TrustedIssuer trusted : trustedIssuers) {
      JwtAuthenticationProvider provider = new JwtAuthenticationProvider(trusted.decoder());
      provider.setJwtAuthenticationConverter(roles());
      if (managers.put(trusted.issuer(), provider::authenticate) != null) {
        throw new IllegalStateException("Two trusted issuers share the issuer " + trusted.issuer());
      }
    }
    return new JwtIssuerAuthenticationManagerResolver(managers::get);
  }

  private static JwtAuthenticationConverter roles() {
    JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
    converter.setJwtGrantedAuthoritiesConverter(new RealmRolesConverter());
    return converter;
  }
}
