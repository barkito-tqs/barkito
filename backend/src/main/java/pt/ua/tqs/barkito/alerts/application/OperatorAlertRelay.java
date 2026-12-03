package pt.ua.tqs.barkito.alerts.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;
import pt.ua.tqs.barkito.alerts.models.OperatorAlert;
import pt.ua.tqs.barkito.alerts.port.AlertChannel;

/**
 * Sends each {@link OperatorAlert} that a module publishes, after the transaction that raised it
 * commits, or at once when it was raised outside a transaction. A failure to send is logged and not
 * thrown: what raised the alert is already stored (for example, the ticket marked overdue), so the
 * operator still sees it on the next load.
 */
@Service
public class OperatorAlertRelay {

  private static final Logger LOG = LoggerFactory.getLogger(OperatorAlertRelay.class);

  private final AlertChannel channel;

  public OperatorAlertRelay(AlertChannel channel) {
    this.channel = channel;
  }

  @TransactionalEventListener(fallbackExecution = true)
  public void relay(OperatorAlert alert) {
    try {
      channel.toOperators(alert);
    } catch (RuntimeException e) {
      LOG.error("Could not send the {} alert of {}", alert.type(), alert.subjectId(), e);
    }
  }
}
