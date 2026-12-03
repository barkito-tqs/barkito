package pt.ua.tqs.barkito.alerts.models;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Something the operator must act on, pushed to every operator who is signed in. A module raises
 * one by publishing it as an event; it is sent once the transaction that raised it commits, so an
 * alert is never sent for a change that was rolled back.
 *
 * @param subjectId the id of what the alert is about, such as the overdue ticket
 */
public record OperatorAlert(AlertType type, UUID subjectId, String message, Instant raisedAt) {

  public OperatorAlert {
    Objects.requireNonNull(type);
    Objects.requireNonNull(subjectId);
    Objects.requireNonNull(message);
    Objects.requireNonNull(raisedAt);
  }
}
