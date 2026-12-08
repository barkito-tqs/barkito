package pt.ua.tqs.barkito.accounts.adapter.security;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.oauth2.jwt.BadJwtException;

/** US-24: a WebSocket connection needs a valid bearer token in its CONNECT frame. */
@Requirement("BRK-66")
class StompAuthorizationTest {

  private final StompSecurityConfig.StompAuthorization authorization =
      new StompSecurityConfig.StompAuthorization(
          token -> {
            throw new BadJwtException("Not a valid token");
          });

  @Test
  void aConnectionWithoutAValidTokenIsRefused() {
    MessageChannel channel = mock(MessageChannel.class);

    assertThatThrownBy(() -> authorization.preSend(connect(null), channel))
        .isInstanceOf(BadCredentialsException.class);
    assertThatThrownBy(() -> authorization.preSend(connect("Bearer banana"), channel))
        .isInstanceOf(BadCredentialsException.class);
  }

  private static Message<byte[]> connect(String authorization) {
    StompHeaderAccessor stomp = StompHeaderAccessor.create(StompCommand.CONNECT);
    if (authorization != null) {
      stomp.addNativeHeader(HttpHeaders.AUTHORIZATION, authorization);
    }
    stomp.setLeaveMutable(true);
    return MessageBuilder.createMessage(new byte[0], stomp.getMessageHeaders());
  }
}
