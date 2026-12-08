package pt.ua.tqs.barkito.alerts;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.lang.reflect.Type;
import java.net.URI;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationEventPublisher;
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
import pt.ua.tqs.barkito.alerts.models.AlertType;
import pt.ua.tqs.barkito.alerts.models.DashboardChange;
import pt.ua.tqs.barkito.alerts.models.DashboardChanged;
import pt.ua.tqs.barkito.alerts.models.OperatorAlert;
import pt.ua.tqs.barkito.bdd.DevTokens;

/**
 * US-24, US-30: an operator signed in over WebSocket gets the operator alerts and the dashboard
 * changes; another role cannot subscribe to them.
 */
@Requirement("BRK-66")
class OperatorAlertsWebSocketIT extends ApiIntegrationTest {

  private static final String OPERATOR_ALERTS = "/topic/operator/alerts";
  private static final String OPERATOR_DASHBOARD = "/topic/operator/dashboard";
  private static final long WAIT_SECONDS = 5;
  private static final long RETRY_MILLIS = 200;
  private static final int ATTEMPTS = 25;

  @LocalServerPort private int port;

  @Autowired private DevTokens tokens;

  @Autowired private ApplicationEventPublisher events;

  private final WebSocketStompClient client =
      new WebSocketStompClient(new StandardWebSocketClient());

  private final BlockingQueue<Map<?, ?>> received = new LinkedBlockingQueue<>();
  private final BlockingQueue<String> errors = new LinkedBlockingQueue<>();

  @AfterEach
  void stopTheClient() {
    client.stop();
  }

  @Test
  void anOperatorGetsTheAlertsRaisedForOperators() throws Exception {
    StompSession session = connectAs(Role.OPERATOR);
    session.subscribe(OPERATOR_ALERTS, new Collector());
    UUID ticket = UUID.randomUUID();
    OperatorAlert raised =
        new OperatorAlert(
            AlertType.TICKET_OVERDUE,
            ticket,
            "The CHARGE ticket missed its deadline.",
            clock.instant());

    Map<?, ?> alert = receiveAfterRaising(raised);

    assertThat(alert).isNotNull();
    assertThat(alert.get("type")).isEqualTo("TICKET_OVERDUE");
    assertThat(alert.get("subjectId")).isEqualTo(ticket.toString());
  }

  /** US-30: the body the web UI reads to know what to reload. */
  @Test
  @Requirement("BRK-72")
  void anOperatorIsToldWhatChangedOnTheDashboard() throws Exception {
    StompSession session = connectAs(Role.OPERATOR);
    session.subscribe(OPERATOR_DASHBOARD, new Collector());
    UUID boat = UUID.randomUUID();

    Map<?, ?> change = receiveAfterRaising(new DashboardChanged(DashboardChange.FLEET, boat));

    assertThat(change).isNotNull();
    assertThat(change.get("what")).isEqualTo("FLEET");
    assertThat(change.get("subjectId")).isEqualTo(boat.toString());
  }

  @Test
  void aTechnicianCannotSubscribeToTheOperatorAlerts() throws Exception {
    StompSession session = connectAs(Role.TECHNICIAN);

    session.subscribe(OPERATOR_ALERTS, new Collector());

    assertThat(errors.poll(WAIT_SECONDS, TimeUnit.SECONDS)).isNotNull();
  }

  /**
   * Raises the event until a message arrives: the in-memory broker sends no receipt for a
   * subscription, so the first ones may be raised before the subscription is in place.
   */
  private Map<?, ?> receiveAfterRaising(Object event) throws InterruptedException {
    Map<?, ?> message = null;
    for (int attempt = 0; message == null && attempt < ATTEMPTS; attempt++) {
      events.publishEvent(event);
      message = received.poll(RETRY_MILLIS, TimeUnit.MILLISECONDS);
    }
    return message;
  }

  private StompSession connectAs(Role role) throws Exception {
    client.setMessageConverter(new JacksonJsonMessageConverter());
    StompHeaders connect = new StompHeaders();
    connect.add(HttpHeaders.AUTHORIZATION, tokens.bearer(role));
    return client
        .connectAsync(
            URI.create("ws://localhost:" + port + "/api/v1/ws"),
            null,
            connect,
            new ErrorCollector())
        .get(WAIT_SECONDS, TimeUnit.SECONDS);
  }

  /** Keeps every alert received on a subscription. */
  private final class Collector extends StompSessionHandlerAdapter {

    @Override
    public Type getPayloadType(StompHeaders headers) {
      return Map.class;
    }

    @Override
    public void handleFrame(StompHeaders headers, Object payload) {
      received.add((Map<?, ?>) payload);
    }
  }

  /** Keeps the ERROR frames the server sends, such as a refused subscription. */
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
      errors.add(exception.getMessage());
    }
  }
}
