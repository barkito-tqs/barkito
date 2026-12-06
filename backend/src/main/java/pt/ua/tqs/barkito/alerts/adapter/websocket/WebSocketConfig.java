package pt.ua.tqs.barkito.alerts.adapter.websocket;

import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

/**
 * The WebSocket endpoint of the web UI: STOMP over a plain WebSocket at {@value #ENDPOINT}, with an
 * in-memory broker for the {@code /topic} destinations. Who may connect and subscribe is decided in
 * the accounts module, from the token sent in the STOMP CONNECT frame.
 */
@Configuration
@EnableWebSocketMessageBroker
class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

  static final String ENDPOINT = "/api/v1/ws";

  static final String TOPICS = "/topic";

  @Override
  public void registerStompEndpoints(StompEndpointRegistry registry) {
    // Any origin: the socket carries no cookie, and every connection must send a bearer token in
    // its CONNECT frame, so a page of another site gains nothing by opening one.
    registry.addEndpoint(ENDPOINT).setAllowedOriginPatterns("*");
  }

  @Override
  public void configureMessageBroker(MessageBrokerRegistry registry) {
    registry.enableSimpleBroker(TOPICS);
  }
}
