package pt.ua.tqs.barkito.bdd;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import pt.ua.tqs.barkito.alerts.models.DashboardChanged;
import pt.ua.tqs.barkito.alerts.models.OperatorAlert;
import pt.ua.tqs.barkito.alerts.port.AlertChannel;

/**
 * Keeps the alerts and dashboard changes sent to the operators instead of pushing them over
 * WebSocket, so the scenarios can check them. The scheduled jobs and other tests may add their own,
 * so a scenario looks only for those about its own tickets and boats.
 */
public class RecordingAlertChannel implements AlertChannel {

  private final List<OperatorAlert> sent = new CopyOnWriteArrayList<>();

  private final List<DashboardChanged> changes = new CopyOnWriteArrayList<>();

  @Override
  public void toOperators(OperatorAlert alert) {
    sent.add(alert);
  }

  public List<OperatorAlert> sent() {
    return List.copyOf(sent);
  }

  @Override
  public void dashboardChanged(DashboardChanged change) {
    changes.add(change);
  }

  /** US-30: the dashboard changes sent so far. */
  public List<DashboardChanged> dashboardChanges() {
    return List.copyOf(changes);
  }
}
