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
 * BR12: warns the end users whose trip is 10 minutes from its maximum duration or has reached it.
 * Each trip is warned in a transaction of its own, so one failure does not stop the others; a
 * failed one is tried again on the next run.
 */
@Component
@ConditionalOnProperty(name = OvertimeWarningJob.ENABLED, matchIfMissing = true)
public class OvertimeWarningJob {

  /** Set to false to turn the job off, for example in tests that move the clock themselves. */
  public static final String ENABLED = "barkito.trips.overtime-warning-job.enabled";

  /** How often the trips in progress are checked, in seconds. */
  static final long CHECK_EVERY_SECONDS = 10;

  private static final Logger LOG = LoggerFactory.getLogger(OvertimeWarningJob.class);

  private final TripService trips;

  public OvertimeWarningJob(TripService trips) {
    this.trips = trips;
  }

  @Scheduled(fixedDelay = CHECK_EVERY_SECONDS, timeUnit = TimeUnit.SECONDS)
  public void warnDueTrips() {
    List<UUID> awaiting;
    try {
      awaiting = trips.tripsAwaitingWarning();
    } catch (RuntimeException e) {
      LOG.error(
          "Could not find the trips awaiting a warning; trying again in {} s",
          CHECK_EVERY_SECONDS,
          e);
      return;
    }
    for (UUID id : awaiting) {
      try {
        trips.warnOvertime(id);
      } catch (RuntimeException e) {
        LOG.error("Could not warn trip {}; trying again in {} s", id, CHECK_EVERY_SECONDS, e);
      }
    }
  }
}
