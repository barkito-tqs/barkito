package pt.ua.tqs.barkito.alerts.adapter.websocket;

import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import pt.ua.tqs.barkito.alerts.models.OperatorAlert;
import pt.ua.tqs.barkito.alerts.port.AlertChannel;

/** Sends the operator alerts to the STOMP topic {@value #OPERATOR_ALERTS}. */
@Component
class StompAlertChannel implements AlertChannel {

  /** Only operators may subscribe to it (accounts' STOMP security). */
  static final String OPERATOR_ALERTS = "/topic/operator/alerts";

  private final SimpMessagingTemplate messages;

  StompAlertChannel(SimpMessagingTemplate messages) {
    this.messages = messages;
  }

  @Override
  public void toOperators(OperatorAlert alert) {
    messages.convertAndSend(OPERATOR_ALERTS, AlertMessage.from(alert));
  }
}
