package pt.ua.tqs.barkito.trips.application;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * BR8: expires the reservations whose 15-minute hold is over, so their boats are AVAILABLE again
 * even when nobody opens the app. Each one expires in a transaction of its own, so one failure does
 * not stop the others; a failed one is tried again on the next run. Reading a reservation also
 * expires it first, so the API never shows one that is due.
 */
@Component
@ConditionalOnProperty(name = ReservationExpiryJob.ENABLED, matchIfMissing = true)
public class ReservationExpiryJob {

  /** Set to false to turn the job off, for example in tests that move the clock themselves. */
  public static final String ENABLED = "barkito.reservations.expiry-job.enabled";

  /** How often the hold of every active reservation is checked, in seconds. */
  static final long CHECK_EVERY_SECONDS = 10;

  private static final Logger LOG = LoggerFactory.getLogger(ReservationExpiryJob.class);

  private final ReservationService reservations;

  public ReservationExpiryJob(ReservationService reservations) {
    this.reservations = reservations;
  }

  @Scheduled(fixedDelay = CHECK_EVERY_SECONDS, timeUnit = TimeUnit.SECONDS)
  public void expireDueReservations() {
    List<UUID> due;
    try {
      due = reservations.dueReservations();
    } catch (RuntimeException e) {
      LOG.error(
          "Could not find the due reservations; trying again in {} s", CHECK_EVERY_SECONDS, e);
      return;
    }
    for (UUID id : due) {
      try {
        reservations.expire(id);
      } catch (RuntimeException e) {
        LOG.error(
            "Could not expire reservation {}; trying again in {} s", id, CHECK_EVERY_SECONDS, e);
      }
    }
  }
}
