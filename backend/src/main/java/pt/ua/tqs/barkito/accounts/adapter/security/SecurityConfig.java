package pt.ua.tqs.barkito.accounts.adapter.security;

import com.nimbusds.jwt.JWTParser;
import jakarta.servlet.DispatcherType;
import java.text.ParseException;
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
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtDecoder;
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
                        "/swagger-ui.html",
                        // BRK-1264: Prometheus scrapes this inside the Compose network and nginx
                        // never proxies /actuator, so it needs no token
                        "/actuator/prometheus")
                    .permitAll()
                    // SLO3: the admin reads the metrics, where the telemetry lag is published
                    .requestMatchers("/actuator/metrics", "/actuator/metrics/**")
                    .hasRole(Role.ADMIN.name())
                    // US-24: the WebSocket handshake; the STOMP CONNECT frame carries the token
                    // and StompSecurityConfig checks it and each subscription
                    .requestMatchers(HttpMethod.GET, "/api/v1/ws")
                    .permitAll()
                    // US-37: the GBFS feed is open data, read by other apps without an account
                    .requestMatchers(HttpMethod.GET, "/api/v1/gbfs/*.json")
                    .permitAll()
                    .requestMatchers("/api/v1/boats/**")
                    .hasRole(Role.OPERATOR.name())
                    .requestMatchers(HttpMethod.GET, "/api/v1/docks/*/boats")
                    .hasRole(Role.END_USER.name())
                    // US-13: where the end user can end a trip
                    .requestMatchers(HttpMethod.GET, "/api/v1/docks/free-berths")
                    .hasRole(Role.END_USER.name())
                    // US-25: the Field Technician picks the berth a towed boat is moored in
                    .requestMatchers(HttpMethod.GET, "/api/v1/docks/*/free-berths")
                    .hasAnyRole(Role.OPERATOR.name(), Role.TECHNICIAN.name())
                    // US-27: the client manager sets how many boats each dock takes
                    .requestMatchers(HttpMethod.GET, "/api/v1/docks/berth-limits")
                    .hasRole(Role.CLIENT_MANAGER.name())
                    .requestMatchers(HttpMethod.PUT, "/api/v1/docks/*/berth-limit")
                    .hasRole(Role.CLIENT_MANAGER.name())
                    // US-04: registering and reading docks; after the narrower rules above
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
                    // US-26: the client manager sets the rules of use
                    .requestMatchers("/api/v1/rules-of-use")
                    .hasRole(Role.CLIENT_MANAGER.name())
                    // US-28: the client manager sets the SLA deadlines
                    .requestMatchers("/api/v1/sla-deadlines")
                    .hasRole(Role.CLIENT_MANAGER.name())
                    // US-31: the client manager reads the business KPIs
                    .requestMatchers(HttpMethod.GET, "/api/v1/kpis")
                    .hasRole(Role.CLIENT_MANAGER.name())
                    // US-32: the client manager reads the platform's technical metrics
                    .requestMatchers(HttpMethod.GET, "/api/v1/technical-metrics")
                    .hasRole(Role.CLIENT_MANAGER.name())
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
    byIssuer(trustedIssuers)
        .forEach(
            (issuer, decoder) -> {
              JwtAuthenticationProvider provider = new JwtAuthenticationProvider(decoder);
              provider.setJwtAuthenticationConverter(roles());
              managers.put(issuer, provider::authenticate);
            });
    return new JwtIssuerAuthenticationManagerResolver(managers::get);
  }

  /**
   * Decodes a token with the decoder of its own {@code iss}, for callers without an HTTP request,
   * such as the STOMP CONNECT frame. A token from any other issuer, or one that is not a JWT, is
   * refused.
   */
  static JwtDecoder issuerDecoder(List<TrustedIssuer> trustedIssuers) {
    Map<String, JwtDecoder> decoders = byIssuer(trustedIssuers);
    return token -> {
      JwtDecoder decoder = decoders.get(issuerOf(token));
      if (decoder == null) {
        throw new BadJwtException("The issuer of the token is not trusted.");
      }
      return decoder.decode(token);
    };
  }

  private static Map<String, JwtDecoder> byIssuer(List<TrustedIssuer> trustedIssuers) {
    Map<String, JwtDecoder> decoders = new HashMap<>();
    for (TrustedIssuer trusted : trustedIssuers) {
      if (decoders.put(trusted.issuer(), trusted.decoder()) != null) {
        throw new IllegalStateException("Two trusted issuers share the issuer " + trusted.issuer());
      }
    }
    return decoders;
  }

  private static String issuerOf(String token) {
    try {
      return JWTParser.parse(token).getJWTClaimsSet().getIssuer();
    } catch (ParseException e) {
      throw new BadJwtException("The token is not a JWT.", e);
    }
  }

  static JwtAuthenticationConverter roles() {
    JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
    converter.setJwtGrantedAuthoritiesConverter(new RealmRolesConverter());
    return converter;
  }
}
