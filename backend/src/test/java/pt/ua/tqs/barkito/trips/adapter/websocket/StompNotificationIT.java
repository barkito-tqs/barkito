package pt.ua.tqs.barkito.trips.adapter.websocket;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.lang.reflect.Type;
import java.net.URI;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.messaging.converter.JacksonJsonMessageConverter;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;
import pt.ua.tqs.barkito.ApiIntegrationTest;
import pt.ua.tqs.barkito.accounts.models.Role;
import pt.ua.tqs.barkito.bdd.DevTokens;
import pt.ua.tqs.barkito.trips.models.OvertimeWarning;
import pt.ua.tqs.barkito.trips.models.TripEndReason;
import pt.ua.tqs.barkito.trips.port.AbandonWarningNotice;
import pt.ua.tqs.barkito.trips.port.LowBatteryNotice;
import pt.ua.tqs.barkito.trips.port.LowBatteryNotice.DockAdvice;
import pt.ua.tqs.barkito.trips.port.OvertimeWarningNotice;
import pt.ua.tqs.barkito.trips.port.TripEndedNotice;
import pt.ua.tqs.barkito.trips.port.TripNotifier;

/**
 * BRK-65: an end user connected over WebSocket gets their own overtime warnings at {@value
 * #NOTICES}, and no one else's; a CONNECT without a valid token is refused.
 */
@Requirement("BRK-65")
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

  @AfterEach
  void stopTheClient() {
    client.stop();
  }

  @Test
  void anEndUserReceivesTheirOvertimeWarning() throws Exception {
    String subject = newEndUser();
    listenAs(subject, received);
    OvertimeWarningNotice sent = aNotice();

    assertThat(sendUntilReceived(subject, sent)).isEqualTo(sent);
  }

  @Test
  @Requirement("BRK-49")
  void anEndUserReceivesTheirLowBatteryWarning() throws Exception {
    String subject = newEndUser();
    BlockingQueue<LowBatteryNotice> lowBattery = new LinkedBlockingQueue<>();
    listenAs(subject, lowBattery, LowBatteryNotice.class);
    LowBatteryNotice sent =
        new LowBatteryNotice(UUID.randomUUID(), 18, DockAdvice.NEAREST_WITH_FREE_BERTH, "Quay", 2);

    LowBatteryNotice notice = null;
    for (int attempt = 0; notice == null && attempt < ATTEMPTS; attempt++) {
      notifier.lowBatteryWarning(subject, sent);
      notice = lowBattery.poll(RETRY_MILLIS, TimeUnit.MILLISECONDS);
    }

    assertThat(notice).isEqualTo(sent);
    assertThat(notice.type()).isEqualTo("LOW_BATTERY");
  }

  @Test
  @Requirement("BRK-64")
  void anEndUserReceivesTheTripEndedNotice() throws Exception {
    String subject = newEndUser();
    BlockingQueue<TripEndedNotice> tripEnded = new LinkedBlockingQueue<>();
    listenAs(subject, tripEnded, TripEndedNotice.class);
    TripEndedNotice sent = new TripEndedNotice(UUID.randomUUID(), TripEndReason.BATTERY_EMPTY, 750);

    TripEndedNotice notice = null;
    for (int attempt = 0; notice == null && attempt < ATTEMPTS; attempt++) {
      notifier.tripEnded(subject, sent);
      notice = tripEnded.poll(RETRY_MILLIS, TimeUnit.MILLISECONDS);
    }

    assertThat(notice).isEqualTo(sent);
    assertThat(notice.type()).isEqualTo("TRIP_ENDED");
  }

  @Test
  @Requirement("BRK-63")
  void anEndUserReceivesTheAbandonWarning() throws Exception {
    String subject = newEndUser();
    BlockingQueue<AbandonWarningNotice> abandon = new LinkedBlockingQueue<>();
    listenAs(subject, abandon, AbandonWarningNotice.class);
    AbandonWarningNotice sent =
        new AbandonWarningNotice(UUID.randomUUID(), Instant.parse("2026-12-14T10:00:00Z"), 2000);

    AbandonWarningNotice notice = null;
    for (int attempt = 0; notice == null && attempt < ATTEMPTS; attempt++) {
      notifier.abandonWarning(subject, sent);
      notice = abandon.poll(RETRY_MILLIS, TimeUnit.MILLISECONDS);
    }

    assertThat(notice).isEqualTo(sent);
    assertThat(notice.type()).isEqualTo("ABANDON_WARNING");
  }

  @Test
  void anEndUserDoesNotReceiveTheWarningsOfAnother() throws Exception {
    String warned = newEndUser();
    BlockingQueue<OvertimeWarningNotice> receivedByOther = new LinkedBlockingQueue<>();
    listenAs(warned, received);
    listenAs(newEndUser(), receivedByOther);

    sendUntilReceived(warned, aNotice());

    assertThat(receivedByOther.poll(RETRY_MILLIS, TimeUnit.MILLISECONDS)).isNull();
  }

  @Test
  void aConnectWithoutATokenIsRefused() {
    assertThatThrownBy(() -> connect(new StompHeaders()).get(WAIT_SECONDS, TimeUnit.SECONDS))
        .isInstanceOf(ExecutionException.class);
  }

  @Test
  void aConnectWithAnInvalidTokenIsRefused() {
    StompHeaders connect = new StompHeaders();
    connect.add(HttpHeaders.AUTHORIZATION, "Bearer not-a-token");

    assertThatThrownBy(() -> connect(connect).get(WAIT_SECONDS, TimeUnit.SECONDS))
        .isInstanceOf(ExecutionException.class);
  }

  private static OvertimeWarningNotice aNotice() {
    return new OvertimeWarningNotice(
        OvertimeWarning.APPROACHING, UUID.randomUUID(), MAX_MINUTES, OVERTIME_CENTS_PER_MINUTE);
  }

  /** Connects as the end user and keeps the overtime warnings they receive in {@code inbox}. */
  private void listenAs(String subject, BlockingQueue<OvertimeWarningNotice> inbox)
      throws Exception {
    listenAs(subject, inbox, OvertimeWarningNotice.class);
  }

  /** Connects as the end user and keeps the notices of type {@code type} they receive. */
  private <T> void listenAs(String subject, BlockingQueue<T> inbox, Class<T> type)
      throws Exception {
    StompHeaders connect = new StompHeaders();
    connect.add(HttpHeaders.AUTHORIZATION, tokens.bearer(Role.END_USER, subject));
    StompSession session = connect(connect).get(WAIT_SECONDS, TimeUnit.SECONDS);
    session.subscribe(NOTICES, new Collector<>(inbox, type));
  }

  /**
   * The in-memory broker sends no receipt for a subscription, so the notice is sent until the
   * subscription is in place and the notice arrives.
   */
  private OvertimeWarningNotice sendUntilReceived(String subject, OvertimeWarningNotice sent)
      throws InterruptedException {
    OvertimeWarningNotice notice = null;
    for (int attempt = 0; notice == null && attempt < ATTEMPTS; attempt++) {
      notifier.overtimeWarning(subject, sent);
      notice = received.poll(RETRY_MILLIS, TimeUnit.MILLISECONDS);
    }
    return notice;
  }

  private CompletableFuture<StompSession> connect(StompHeaders connect) {
    client.setMessageConverter(new JacksonJsonMessageConverter());
    return client.connectAsync(
        URI.create("ws://localhost:" + port + "/api/v1/ws"),
        null,
        connect,
        new StompSessionHandlerAdapter() {});
  }

  /** Keeps every notice received on the subscription. */
  private static final class Collector<T> extends StompSessionHandlerAdapter {

    private final BlockingQueue<T> inbox;
    private final Class<T> type;

    Collector(BlockingQueue<T> inbox, Class<T> type) {
      this.inbox = inbox;
      this.type = type;
    }

    @Override
    public Type getPayloadType(StompHeaders headers) {
      return type;
    }

    @Override
    public void handleFrame(StompHeaders headers, Object payload) {
      inbox.add(type.cast(payload));
    }
  }
}
