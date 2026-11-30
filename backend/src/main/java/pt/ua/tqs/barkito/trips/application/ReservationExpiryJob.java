package pt.ua.tqs.barkito.trips.application;

import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * BR8: expires the reservations whose 15-minute hold is over, so their boats are AVAILABLE again
 * even when nobody opens the app. Reading a reservation also expires it first, so the API never
 * shows one that is due.
 */
@Component
public class ReservationExpiryJob {

  /** How often the hold of every active reservation is checked, in seconds. */
  static final long CHECK_EVERY_SECONDS = 10;

  private static final Logger LOG = LoggerFactory.getLogger(ReservationExpiryJob.class);

  private final ReservationService reservations;

  public ReservationExpiryJob(ReservationService reservations) {
    this.reservations = reservations;
  }

  @Scheduled(fixedDelay = CHECK_EVERY_SECONDS, timeUnit = TimeUnit.SECONDS)
  public void expireDueReservations() {
    try {
      reservations.expireDue();
    } catch (RuntimeException e) {
      LOG.error(
          "Could not expire the due reservations; trying again in {} s", CHECK_EVERY_SECONDS, e);
    }
  }
}
