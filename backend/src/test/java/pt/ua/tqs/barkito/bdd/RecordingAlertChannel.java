package pt.ua.tqs.barkito.bdd;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import pt.ua.tqs.barkito.alerts.models.OperatorAlert;
import pt.ua.tqs.barkito.alerts.port.AlertChannel;

/**
 * Keeps the alerts sent to the operators instead of pushing them over WebSocket, so the scenarios
 * can check them. The scheduled jobs may add alerts of other tests, so a scenario looks only for
 * the alerts about its own tickets.
 */
public class RecordingAlertChannel implements AlertChannel {

  private final List<OperatorAlert> sent = new CopyOnWriteArrayList<>();

  @Override
  public void toOperators(OperatorAlert alert) {
    sent.add(alert);
  }

  public List<OperatorAlert> sent() {
    return List.copyOf(sent);
  }
}
