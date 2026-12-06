package pt.ua.tqs.barkito.trips.adapter.websocket;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Type;
import java.net.URI;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.messaging.converter.JacksonJsonMessageConverter;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;
import pt.ua.tqs.barkito.ApiIntegrationTest;
import pt.ua.tqs.barkito.accounts.models.Role;
import pt.ua.tqs.barkito.bdd.DevTokens;
import pt.ua.tqs.barkito.trips.models.OvertimeWarning;
import pt.ua.tqs.barkito.trips.port.OvertimeWarningNotice;
import pt.ua.tqs.barkito.trips.port.TripNotifier;

/**
 * BRK-65: an end user connected over WebSocket gets their own overtime warnings at {@value
 * #NOTICES}; a CONNECT without a token is refused.
 */
class StompNotificationIT extends ApiIntegrationTest {

  private static final String NOTICES = "/user/queue/notices";
  private static final long WAIT_SECONDS = 5;
  private static final long RETRY_MILLIS = 200;
  private static final int ATTEMPTS = 25;
  private static final int MAX_MINUTES = 90;
  private static final int OVERTIME_CENTS_PER_MINUTE = 75;

  @LocalServerPort private int port;

  @Autowired private DevTokens tokens;

  @Autowired private TripNotifier notifier;

  private final WebSocketStompClient client =
      new WebSocketStompClient(new StandardWebSocketClient());

  private final BlockingQueue<OvertimeWarningNotice> received = new LinkedBlockingQueue<>();
  private final BlockingQueue<String> errors = new LinkedBlockingQueue<>();

  @AfterEach
  void stopTheClient() {
    client.stop();
  }

  @Test
  void anEndUserReceivesTheirOvertimeWarning() throws Exception {
    String subject = newEndUser();
    StompHeaders connect = new StompHeaders();
    connect.add(HttpHeaders.AUTHORIZATION, tokens.bearer(Role.END_USER, subject));
    StompSession session = connect(connect).get(WAIT_SECONDS, TimeUnit.SECONDS);
    session.subscribe(NOTICES, new Collector());
    OvertimeWarningNotice sent =
        new OvertimeWarningNotice(
            OvertimeWarning.APPROACHING, UUID.randomUUID(), MAX_MINUTES, OVERTIME_CENTS_PER_MINUTE);

    // The in-memory broker sends no receipt for a subscription, so the notice is sent until the
    // subscription is in place and the notice arrives.
    OvertimeWarningNotice notice = null;
    for (int attempt = 0; notice == null && attempt < ATTEMPTS; attempt++) {
      notifier.overtimeWarning(subject, sent);
      notice = received.poll(RETRY_MILLIS, TimeUnit.MILLISECONDS);
    }

    assertThat(notice).isEqualTo(sent);
  }

  @Test
  void aConnectWithoutATokenIsRefused() throws Exception {
    try {
      connect(new StompHeaders()).get(WAIT_SECONDS, TimeUnit.SECONDS);
    } catch (ExecutionException | TimeoutException refused) {
      errors.add(String.valueOf(refused.getMessage()));
    }

    assertThat(errors.poll(WAIT_SECONDS, TimeUnit.SECONDS)).isNotNull();
  }

  private CompletableFuture<StompSession> connect(StompHeaders connect) {
    client.setMessageConverter(new JacksonJsonMessageConverter());
    return client.connectAsync(
        URI.create("ws://localhost:" + port + "/api/v1/ws"), null, connect, new ErrorCollector());
  }

  /** Keeps every notice received on the subscription. */
  private final class Collector extends StompSessionHandlerAdapter {

    @Override
    public Type getPayloadType(StompHeaders headers) {
      return OvertimeWarningNotice.class;
    }

    @Override
    public void handleFrame(StompHeaders headers, Object payload) {
      received.add((OvertimeWarningNotice) payload);
    }
  }

  /** Keeps the ERROR frames and the transport errors of the session, such as a refused CONNECT. */
  private final class ErrorCollector extends StompSessionHandlerAdapter {

    @Override
    public Type getPayloadType(StompHeaders headers) {
      return String.class;
    }

    @Override
    public void handleFrame(StompHeaders headers, Object payload) {
      errors.add(String.valueOf(headers.getFirst("message")));
    }

    @Override
    public void handleException(
        StompSession session,
        StompCommand command,
        StompHeaders headers,
        byte[] payload,
        Throwable exception) {
      errors.add(String.valueOf(exception.getMessage()));
    }

    @Override
    public void handleTransportError(StompSession session, Throwable exception) {
      errors.add(String.valueOf(exception.getMessage()));
    }
  }
}
