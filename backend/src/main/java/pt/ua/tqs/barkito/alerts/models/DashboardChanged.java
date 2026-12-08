package pt.ua.tqs.barkito.alerts.models;

import java.util.Objects;
import java.util.UUID;

/**
 * Something on the operator dashboard changed (US-30). A module publishes it as an event; it is
 * pushed to the operators once the transaction that raised it commits, and the web UI reloads what
 * changed.
 *
 * @param subjectId the id of the boat or ticket that changed
 */
public record DashboardChanged(DashboardChange what, UUID subjectId) {

  public DashboardChanged {
    Objects.requireNonNull(what);
    Objects.requireNonNull(subjectId);
  }
}
