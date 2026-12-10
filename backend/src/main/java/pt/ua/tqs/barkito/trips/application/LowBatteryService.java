package pt.ua.tqs.barkito.trips.application;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;
import pt.ua.tqs.barkito.alerts.models.AlertType;
import pt.ua.tqs.barkito.alerts.models.OperatorAlert;
import pt.ua.tqs.barkito.fleet.application.DockService;
import pt.ua.tqs.barkito.fleet.application.NearestDock;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatStatusRecorded;
import pt.ua.tqs.barkito.fleet.models.Position;
import pt.ua.tqs.barkito.trips.models.BatteryAlert;
import pt.ua.tqs.barkito.trips.models.Trip;
import pt.ua.tqs.barkito.trips.models.TripStatus;
import pt.ua.tqs.barkito.trips.port.LowBatteryNotice;
import pt.ua.tqs.barkito.trips.port.LowBatteryNotice.DockAdvice;
import pt.ua.tqs.barkito.trips.port.TripNotifier;
import pt.ua.tqs.barkito.trips.repository.TripRepository;

/**
 * US-08, BR7: on each telemetry reading of a boat on a trip, warns the end user once the battery is
 * at {@link Trip#LOW_BATTERY_PERCENT} or less, sending them to the nearest dock with a free berth
 * (BR14), and alerts the operators once it is at {@link Trip#CRITICAL_BATTERY_PERCENT} or less, or
 * already low with no free berth anywhere. Each goes once per trip, marked on the trip.
 *
 * <p>It runs once the reading's transaction commits, in a new transaction of its own, so a failure
 * is logged without failing or rolling back the reading, and a reading that is tried again after a
 * collision does not warn twice.
 */
@Service
public class LowBatteryService {

  private static final Logger LOG = LoggerFactory.getLogger(LowBatteryService.class);

  private final TripRepository trips;
  private final DockService docks;
  private final TripNotifier notifier;
  private final ApplicationEventPublisher events;
  private final Clock clock;
  private final TransactionTemplate transaction;

  public LowBatteryService(
      TripRepository trips,
      DockService docks,
      TripNotifier notifier,
      ApplicationEventPublisher events,
      Clock clock,
      PlatformTransactionManager transactionManager) {
    this.trips = trips;
    this.docks = docks;
    this.notifier = notifier;
    this.events = events;
    this.clock = clock;
    this.transaction = new TransactionTemplate(transactionManager);
    // After the reading's commit its transaction is still bound to the thread; do not join it.
    this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
  }

  @TransactionalEventListener(fallbackExecution = true)
  public void onBoatStatusRecorded(BoatStatusRecorded event) {
    Boat boat = event.boat();
    Optional<BoatStatus> status = boat.status();
    if (boat.state() != BoatState.IN_USE
        || status.isEmpty()
        || status.get().batteryPercent() > Trip.LOW_BATTERY_PERCENT) {
      return;
    }
    try {
      // The user is told only once the trip's mark is stored, so a failed commit cannot warn twice.
      Optional<Warning> warning = transaction.execute(done -> check(boat, status.get()));
      if (warning != null) {
        warning.ifPresent(w -> notifier.lowBatteryWarning(w.customerId(), w.notice()));
      }
    } catch (RuntimeException e) {
      LOG.error("Could not check the low battery of boat {}", boat.code(), e);
    }
  }

  private Optional<Warning> check(Boat boat, BoatStatus status) {
    return trips
        .findLockedByBoatIdAndStatus(boat.id(), TripStatus.IN_PROGRESS)
        .flatMap(trip -> warn(trip, boat, status));
  }

  /**
   * Marks the alerts the trip owes and publishes the operators' alert, which the alerts module
   * sends after the commit; returns the end user's warning, to be sent after the commit too.
   */
  private Optional<Warning> warn(Trip trip, Boat boat, BoatStatus status) {
    int battery = status.batteryPercent();
    Destination destination = destination(trip, status.position());
    Set<BatteryAlert> due =
        trip.dueBatteryAlerts(battery, destination.advice() == DockAdvice.NEAREST_FULL);
    if (due.isEmpty()) {
      return Optional.empty();
    }
    Instant now = clock.instant();
    trip.markBatteryAlerts(due, now);
    trips.save(trip);
    if (due.contains(BatteryAlert.OPERATOR)) {
      events.publishEvent(
          new OperatorAlert(
              AlertType.LOW_BATTERY, boat.id(), alertMessage(boat, battery, destination), now));
    }
    if (!due.contains(BatteryAlert.USER)) {
      return Optional.empty();
    }
    return Optional.of(
        new Warning(
            trip.customerId(),
            new LowBatteryNotice(
                trip.id(),
                battery,
                destination.advice(),
                destination.dock(),
                destination.freeBerths())));
  }

  /**
   * Where to send the end user: the nearest dock with a free berth; with none free, the nearest
   * dock; with no position, the dock the trip started from; otherwise nowhere in particular.
   */
  private Destination destination(Trip trip, Position position) {
    if (position == null) {
      return trip.startDockId()
          .flatMap(docks::findById)
          .map(start -> new Destination(DockAdvice.TRIP_START, start.dock().name(), 0))
          .orElse(new Destination(DockAdvice.NONE, null, 0));
    }
    Optional<NearestDock> free = docks.nearestDockWithFreeBerth(position);
    if (free.isPresent()) {
      return new Destination(
          DockAdvice.NEAREST_WITH_FREE_BERTH, free.get().dock().name(), free.get().freeBerths());
    }
    return docks
        .nearestDock(position)
        .map(full -> new Destination(DockAdvice.NEAREST_FULL, full.dock().name(), 0))
        .orElse(new Destination(DockAdvice.NONE, null, 0));
  }

  private static String alertMessage(Boat boat, int battery, Destination destination) {
    if (destination.advice() == DockAdvice.NEAREST_FULL) {
      return "%s at %d %% battery and no free berth at %s"
          .formatted(boat.code(), battery, destination.dock());
    }
    return "%s at %d %% battery on a trip".formatted(boat.code(), battery);
  }

  private record Destination(DockAdvice advice, String dock, long freeBerths) {}

  /** The warning owed to an end user, sent once the trip's mark is committed. */
  private record Warning(String customerId, LowBatteryNotice notice) {}
}
