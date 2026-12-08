package pt.ua.tqs.barkito.accounts.adapter.security;

import java.util.List;
import java.util.Map;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import pt.ua.tqs.barkito.accounts.models.Role;

/**
 * Who may use the WebSocket endpoint (US-24). The handshake is open, because a browser cannot send
 * a header with it; the STOMP CONNECT frame must then carry the same bearer token as the REST API,
 * and a subscription is allowed only to the role its destination belongs to. Clients only listen:
 * anything they send to a destination is refused.
 */
@Configuration
class StompSecurityConfig implements WebSocketMessageBrokerConfigurer {

  private static final String BEARER = "Bearer ";

  /** The destinations each role may subscribe to, by prefix; anything else is refused. */
  private static final Map<String, Role> SUBSCRIPTIONS =
      Map.of(
          "/topic/operator/", Role.OPERATOR,
          // BRK-65: the end user's own notices; the broker sends each user only their own
          "/user/queue/", Role.END_USER);

  private final JwtDecoder decoder;

  StompSecurityConfig(List<TrustedIssuer> trustedIssuers) {
    this.decoder = SecurityConfig.issuerDecoder(trustedIssuers);
  }

  @Override
  public void configureClientInboundChannel(ChannelRegistration registration) {
    registration.interceptors(new StompAuthorization(decoder));
  }

  static final class StompAuthorization implements ChannelInterceptor {

    private final JwtDecoder decoder;

    StompAuthorization(JwtDecoder decoder) {
      this.decoder = decoder;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
      StompHeaderAccessor stomp =
          MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
      if (stomp == null || stomp.getCommand() == null) {
        return message;
      }
      switch (stomp.getCommand()) {
        case CONNECT, STOMP -> stomp.setUser(authenticate(stomp));
        case SUBSCRIBE -> authorize(stomp);
        case SEND -> throw new AccessDeniedException("Clients cannot send messages.");
        default -> {
          // DISCONNECT, UNSUBSCRIBE, ACK and NACK need no check.
        }
      }
      return message;
    }

    private Authentication authenticate(StompHeaderAccessor stomp) {
      String header = stomp.getFirstNativeHeader(HttpHeaders.AUTHORIZATION);
      if (header == null || !header.startsWith(BEARER)) {
        throw new BadCredentialsException("A bearer token is required.");
      }
      try {
        return SecurityConfig.roles().convert(decoder.decode(header.substring(BEARER.length())));
      } catch (JwtException e) {
        throw new BadCredentialsException("The bearer token is not valid.", e);
      }
    }

    private static void authorize(StompHeaderAccessor stomp) {
      String destination = stomp.getDestination();
      Role role =
          SUBSCRIPTIONS.entrySet().stream()
              .filter(rule -> destination != null && destination.startsWith(rule.getKey()))
              .map(Map.Entry::getValue)
              .findFirst()
              .orElseThrow(() -> new AccessDeniedException("Unknown destination."));
      if (!(stomp.getUser() instanceof Authentication user)
          || user.getAuthorities().stream()
              .noneMatch(
                  a -> a.getAuthority().equals(RealmRolesConverter.AUTHORITY_PREFIX + role))) {
        throw new AccessDeniedException("Your role cannot subscribe to " + destination + ".");
      }
    }
  }
}
