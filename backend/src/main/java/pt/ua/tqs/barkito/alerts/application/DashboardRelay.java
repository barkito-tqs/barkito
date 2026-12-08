package pt.ua.tqs.barkito.alerts.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;
import pt.ua.tqs.barkito.alerts.models.DashboardChange;
import pt.ua.tqs.barkito.alerts.models.DashboardChanged;
import pt.ua.tqs.barkito.alerts.port.AlertChannel;
import pt.ua.tqs.barkito.fleet.models.BoatStateChanged;
import pt.ua.tqs.barkito.fleet.models.BoatStatusRecorded;

/**
 * US-30: tells the operators that the dashboard changed, after the transaction that changed it
 * commits, so the dashboard updates live: each boat state change and telemetry reading of the
 * fleet, and each {@link DashboardChanged} another module publishes. A failure to send is logged
 * and not thrown: the change is stored, and the operator sees it on the next load.
 */
@Service
public class DashboardRelay {

  private static final Logger LOG = LoggerFactory.getLogger(DashboardRelay.class);

  private final AlertChannel channel;

  public DashboardRelay(AlertChannel channel) {
    this.channel = channel;
  }

  @TransactionalEventListener(fallbackExecution = true)
  public void onBoatStateChanged(BoatStateChanged event) {
    send(new DashboardChanged(DashboardChange.FLEET, event.boat().id()));
  }

  @TransactionalEventListener(fallbackExecution = true)
  public void onBoatStatusRecorded(BoatStatusRecorded event) {
    send(new DashboardChanged(DashboardChange.FLEET, event.boat().id()));
  }

  @TransactionalEventListener(fallbackExecution = true)
  public void onDashboardChanged(DashboardChanged change) {
    send(change);
  }

  private void send(DashboardChanged change) {
    try {
      channel.dashboardChanged(change);
    } catch (RuntimeException e) {
      LOG.error("Could not send the {} change of {}", change.what(), change.subjectId(), e);
    }
  }
}
