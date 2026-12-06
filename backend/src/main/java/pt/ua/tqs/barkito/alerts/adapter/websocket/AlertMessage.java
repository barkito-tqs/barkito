package pt.ua.tqs.barkito.alerts.adapter.websocket;

import java.time.Instant;
import java.util.UUID;
import pt.ua.tqs.barkito.alerts.models.AlertType;
import pt.ua.tqs.barkito.alerts.models.OperatorAlert;

/** The JSON body of an alert pushed over WebSocket. */
record AlertMessage(AlertType type, UUID subjectId, String message, Instant raisedAt) {

  static AlertMessage from(OperatorAlert alert) {
    return new AlertMessage(alert.type(), alert.subjectId(), alert.message(), alert.raisedAt());
  }
}
