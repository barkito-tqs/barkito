package pt.ua.tqs.barkito.maintenance.application;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * US-24: marks overdue the open tickets that missed their SLA deadline (BR18), and US-25 the TOW
 * tickets nobody arrived at by their on-site deadline, and alerts the operator, even when nobody
 * opens the app. Each ticket is marked in a transaction of its own, so one failure does not stop
 * the others; a failed one is tried again on the next run.
 */
@Component
@ConditionalOnProperty(name = OverdueTicketJob.ENABLED, matchIfMissing = true)
public class OverdueTicketJob {

  /** Set to false to turn the job off, for example in tests that move the clock themselves. */
  public static final String ENABLED = "barkito.maintenance.overdue-job.enabled";

  /** How often the SLA deadline of every open ticket is checked, in seconds. */
  static final long CHECK_EVERY_SECONDS = 10;

  private static final Logger LOG = LoggerFactory.getLogger(OverdueTicketJob.class);

  private final TicketService tickets;

  public OverdueTicketJob(TicketService tickets) {
    this.tickets = tickets;
  }

  @Scheduled(fixedDelay = CHECK_EVERY_SECONDS, timeUnit = TimeUnit.SECONDS)
  public void markOverdueTickets() {
    markBreachedTickets();
    markMissedOnSiteTargets();
  }

  /** US-24: the open tickets past their SLA deadline (BR18). */
  private void markBreachedTickets() {
    List<UUID> breached;
    try {
      breached = tickets.breachedTickets();
    } catch (RuntimeException e) {
      LOG.error("Could not find the overdue tickets; trying again in {} s", CHECK_EVERY_SECONDS, e);
      return;
    }
    for (UUID id : breached) {
      try {
        tickets.markOverdue(id);
      } catch (RuntimeException e) {
        LOG.error(
            "Could not mark ticket {} overdue; trying again in {} s", id, CHECK_EVERY_SECONDS, e);
      }
    }
  }

  /** US-25: the TOW tickets nobody arrived at by their on-site deadline (BR18). */
  private void markMissedOnSiteTargets() {
    List<UUID> missed;
    try {
      missed = tickets.missedOnSiteTargets();
    } catch (RuntimeException e) {
      LOG.error(
          "Could not find the missed on-site targets; trying again in {} s",
          CHECK_EVERY_SECONDS,
          e);
      return;
    }
    for (UUID id : missed) {
      try {
        tickets.markOnSiteOverdue(id);
      } catch (RuntimeException e) {
        LOG.error(
            "Could not mark the on-site target of ticket {} missed; trying again in {} s",
            id,
            CHECK_EVERY_SECONDS,
            e);
      }
    }
  }
}
