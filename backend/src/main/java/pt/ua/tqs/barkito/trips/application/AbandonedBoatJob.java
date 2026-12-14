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
 * BR15: checks the trips in progress whose boat has been stationary for 5 minutes or more, warning
 * the end user once. Each trip is checked in a transaction of its own, so one failure does not stop
 * the others; a failed one is tried again on the next run.
 */
@Component
@ConditionalOnProperty(name = AbandonedBoatJob.ENABLED, matchIfMissing = true)
public class AbandonedBoatJob {

  /** Set to false to turn the job off, for example in tests that move the clock themselves. */
  public static final String ENABLED = "barkito.trips.abandoned-boat-job.enabled";

  /** How often the trips in progress are checked, in seconds. */
  static final long CHECK_EVERY_SECONDS = 10;

  private static final Logger LOG = LoggerFactory.getLogger(AbandonedBoatJob.class);

  private final TripService trips;

  public AbandonedBoatJob(TripService trips) {
    this.trips = trips;
  }

  @Scheduled(fixedDelay = CHECK_EVERY_SECONDS, timeUnit = TimeUnit.SECONDS)
  public void checkDueTrips() {
    List<UUID> stationary;
    try {
      stationary = trips.tripsStationaryTooLong();
    } catch (RuntimeException e) {
      LOG.error(
          "Could not find the trips whose boat has been stationary too long; trying again in {} s",
          CHECK_EVERY_SECONDS,
          e);
      return;
    }
    for (UUID id : stationary) {
      try {
        trips.checkAbandoned(id);
      } catch (RuntimeException e) {
        LOG.error(
            "Could not check trip {} for abandonment; trying again in {} s",
            id,
            CHECK_EVERY_SECONDS,
            e);
      }
    }
  }
}
