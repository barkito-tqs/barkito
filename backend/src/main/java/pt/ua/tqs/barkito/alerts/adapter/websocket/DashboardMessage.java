package pt.ua.tqs.barkito.alerts.adapter.websocket;

import java.util.UUID;
import pt.ua.tqs.barkito.alerts.models.DashboardChange;
import pt.ua.tqs.barkito.alerts.models.DashboardChanged;

/** The JSON body of a dashboard change pushed over WebSocket. */
record DashboardMessage(DashboardChange what, UUID subjectId) {

  static DashboardMessage from(DashboardChanged change) {
    return new DashboardMessage(change.what(), change.subjectId());
  }
}
