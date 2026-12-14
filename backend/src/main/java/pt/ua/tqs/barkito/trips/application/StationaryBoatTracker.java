package pt.ua.tqs.barkito.trips.application;

import java.time.Clock;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatStatusRecorded;
import pt.ua.tqs.barkito.trips.models.Trip;
import pt.ua.tqs.barkito.trips.models.TripStatus;
import pt.ua.tqs.barkito.trips.repository.TripRepository;

/**
 * BR15: on each telemetry reading of a boat on a trip, follows its position to track how long the
 * boat has been stationary. A reading with no position changes nothing, and a position more than
 * {@link Trip#STATIONARY_RADIUS_METRES} from the anchor starts a new stop (the stop time and the
 * earlier warning are reset, so a new stop is warned again).
 *
 * <p>It runs once the reading's transaction commits, in a new transaction of its own, so a failure
 * is logged without failing or rolling back the reading.
 */
@Service
public class StationaryBoatTracker {

  private static final Logger LOG = LoggerFactory.getLogger(StationaryBoatTracker.class);

  private final TripRepository trips;
  private final Clock clock;
  private final TransactionTemplate transaction;

  public StationaryBoatTracker(
      TripRepository trips, Clock clock, PlatformTransactionManager transactionManager) {
    this.trips = trips;
    this.clock = clock;
    this.transaction = new TransactionTemplate(transactionManager);
    // After the reading's commit its transaction is still bound to the thread; do not join it.
    this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
  }

  @TransactionalEventListener(fallbackExecution = true)
  public void onBoatStatusRecorded(BoatStatusRecorded event) {
    Boat boat = event.boat();
    Optional<BoatStatus> status = boat.status();
    if (boat.state() != BoatState.IN_USE || status.isEmpty()) {
      return;
    }
    try {
      transaction.execute(done -> track(boat, status.get()));
    } catch (RuntimeException e) {
      LOG.error("Could not track the position of boat {}", boat.code(), e);
    }
  }

  /** Follows the position of the boat's trip in progress; nothing when there is none. */
  private Void track(Boat boat, BoatStatus status) {
    trips
        .findLockedByBoatIdAndStatus(boat.id(), TripStatus.IN_PROGRESS)
        .ifPresent(
            trip -> {
              trip.trackPosition(status.position(), clock.instant());
              trips.save(trip);
            });
    return null;
  }
}
