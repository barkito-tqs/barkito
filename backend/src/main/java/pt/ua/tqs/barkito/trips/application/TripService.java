package pt.ua.tqs.barkito.trips.application;

import static pt.ua.tqs.barkito.trips.application.TripEndRefusal.BERTH_NOT_IN_SERVICE;
import static pt.ua.tqs.barkito.trips.application.TripEndRefusal.BERTH_TAKEN;
import static pt.ua.tqs.barkito.trips.application.TripEndRefusal.DOCK_FULL;
import static pt.ua.tqs.barkito.trips.application.TripEndRefusal.NOT_MOORED;
import static pt.ua.tqs.barkito.trips.application.TripEndRefusal.WRONG_DOCK;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;
import pt.ua.tqs.barkito.fleet.application.BoatNotFoundException;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.application.DockDetails;
import pt.ua.tqs.barkito.fleet.application.DockService;
import pt.ua.tqs.barkito.fleet.models.Berth;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatProblemReported;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStateChanged;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.Position;
import pt.ua.tqs.barkito.fleet.models.ProblemCategory;
import pt.ua.tqs.barkito.payments.application.DepositService;
import pt.ua.tqs.barkito.trips.models.Abandonment;
import pt.ua.tqs.barkito.trips.models.Reservation;
import pt.ua.tqs.barkito.trips.models.Trip;
import pt.ua.tqs.barkito.trips.models.TripEndReason;
import pt.ua.tqs.barkito.trips.models.TripPrice;
import pt.ua.tqs.barkito.trips.models.TripStatus;
import pt.ua.tqs.barkito.trips.port.AbandonWarningNotice;
import pt.ua.tqs.barkito.trips.port.BoatControl;
import pt.ua.tqs.barkito.trips.port.OvertimeWarningNotice;
import pt.ua.tqs.barkito.trips.port.TripEndedNotice;
import pt.ua.tqs.barkito.trips.port.TripNotifier;
import pt.ua.tqs.barkito.trips.repository.ReservationRepository;
import pt.ua.tqs.barkito.trips.repository.TripRepository;

/**
 * US-13: an end user ends their trip at a dock. The boat leaves IN_USE (BR20), the trip records the
 * berth and its price (BR11) plus the hold fee of its reservation (BR8), the boat is locked and the
 * price is settled from the deposit (US-17). All of it runs in one transaction, so when the lock
 * command or the payment gateway fails nothing is ended and the user can try again; both are safe
 * to repeat. The trip row is locked first, so two requests ending one trip (a double click, a
 * retry) end it once. BR12: the end user of a trip in progress is warned before and at its maximum
 * duration, each warning once. BR16: a boat that runs out of battery or reports a fault outside a
 * dock ends its trip on the canal, with no berth and no towing fee, and the end user is told after
 * the transaction commits. BR15: the end user of a trip whose boat has been stationary for 5
 * minutes is warned, each stop once; one left for 10 minutes is abandoned, charged until the moment
 * it stopped, with the recovery fee of its boat type outside a dock, and the end user is told after
 * the transaction commits.
 */
@Service
public class TripService {

  private static final Logger LOG = LoggerFactory.getLogger(TripService.class);

  private final TripRepository trips;
  private final ReservationRepository reservations;
  private final BoatService boats;
  private final DockService docks;
  private final BoatControl boatControl;
  private final DepositService deposits;
  private final TripNotifier notifier;
  private final Clock clock;
  private final ApplicationEventPublisher events;

  public TripService(
      TripRepository trips,
      ReservationRepository reservations,
      BoatService boats,
      DockService docks,
      BoatControl boatControl,
      DepositService deposits,
      TripNotifier notifier,
      Clock clock,
      ApplicationEventPublisher events) {
    this.trips = trips;
    this.reservations = reservations;
    this.boats = boats;
    this.docks = docks;
    this.boatControl = boatControl;
    this.deposits = deposits;
    this.notifier = notifier;
    this.clock = clock;
    this.events = events;
  }

  /**
   * US-29: the customer's ended trips that keep the breakdown of their price, the last one to end
   * first, each with its boat's code and the names of the docks it went from and to. The boats,
   * berths and docks of all the trips are read at once.
   */
  @Transactional(readOnly = true)
  public List<PastTrip> pastTrips(String customerId) {
    List<Trip> ended =
        trips.findByCustomerIdAndStatusAndUnlockCentsNotNullOrderByEndedAtDesc(
            customerId, TripStatus.ENDED);
    if (ended.isEmpty()) {
      return List.of();
    }
    Map<UUID, String> boatCodes =
        boats.findAllById(ended.stream().map(Trip::boatId).collect(Collectors.toSet())).stream()
            .collect(Collectors.toMap(Boat::id, Boat::code));
    Map<UUID, UUID> endDocks =
        docks.docksOfBerths(
            ended.stream()
                .map(Trip::endBerthId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet()));
    Set<UUID> dockIds = new HashSet<>(endDocks.values());
    ended.forEach(trip -> trip.startDockId().ifPresent(dockIds::add));
    Map<UUID, String> dockNames = docks.dockNames(dockIds);
    return ended.stream()
        .map(
            trip ->
                new PastTrip(
                    trip,
                    boatCodes.get(trip.boatId()),
                    trip.startDockId().map(dockNames::get).orElse(null),
                    Optional.ofNullable(trip.endBerthId())
                        .map(endDocks::get)
                        .map(dockNames::get)
                        .orElse(null)))
        .toList();
  }

  /** US-31: the trips under way at some moment from {@code start} until before {@code end}. */
  @Transactional(readOnly = true)
  public List<Trip> tripsBetween(Instant start, Instant end) {
    return trips.findUnderWayBetween(start, end);
  }

  /** The customer's trip in progress, with its boat. */
  @Transactional(readOnly = true)
  public Optional<TripDetails> currentTrip(String customerId) {
    return trips
        .findByCustomerIdAndStatus(customerId, TripStatus.IN_PROGRESS)
        .map(trip -> new TripDetails(trip, boatOf(trip)));
  }

  /**
   * Ends the customer's trip in progress in the berth they chose. BR14: the boat must report being
   * at a dock, the berth must be of that dock, in service and free, and the dock below its berth
   * limit; otherwise nothing changes and the refusal names the nearest dock with a free berth,
   * measured from the boat, or from the dock it is at. US-38: with a {@code problem} (and an
   * optional {@code note}) the boat goes to REPAIR_REQUIRED whatever its charger and battery
   * (BR20), and {@link BoatProblemReported} is published so its REPAIR ticket gets the report; the
   * price does not change.
   *
   * @throws NoTripInProgressException when the customer has no trip in progress
   * @throws TripEndRefusedException when the berth cannot take the boat
   */
  @Transactional
  public TripDetails endCurrentTrip(
      String customerId, UUID berthId, ProblemCategory problem, String note) {
    Trip trip =
        trips
            .findLockedByCustomerIdAndStatus(customerId, TripStatus.IN_PROGRESS)
            .orElseThrow(NoTripInProgressException::new);
    Boat boat = boatOf(trip);
    requireFreeBerthAtTheBoatsDock(boat, berthId);
    Boat afterTrip = boats.endTrip(boat.id(), berthId, problem != null);
    if (problem != null) {
      events.publishEvent(new BoatProblemReported(boat.id(), problem, note));
    }
    trip.end(berthId, clock.instant(), holdFeeOf(trip));
    Trip ended = trips.saveAndFlush(trip);
    boatControl.lock(afterTrip.code());
    settleOrUnlockAgain(ended, afterTrip.code());
    return new TripDetails(ended, afterTrip);
  }

  /**
   * The boat is locked before the deposit is settled, so a boat that refuses the lock is never
   * charged for. When the payment then fails, the transaction rolls back and the trip goes on, so
   * the boat is unlocked again; the end user can try ending the trip once more.
   */
  private void settleOrUnlockAgain(Trip ended, String boatCode) {
    try {
      deposits.settle(ended.id(), ended.priceCents());
    } catch (RuntimeException paymentFailed) {
      try {
        boatControl.unlock(boatCode);
      } catch (RuntimeException unlockFailed) {
        paymentFailed.addSuppressed(unlockFailed);
      }
      throw paymentFailed;
    }
  }

  /** BR12: the ids of the trips in progress whose end user is owed a warning now. */
  @Transactional(readOnly = true)
  public List<UUID> tripsAwaitingWarning() {
    return trips.findIdsDueAWarning(
        clock.instant(), Math.toIntExact(Trip.WARNING_BEFORE_MAX.toMinutes()));
  }

  /**
   * BR12: warns the end user of the trip if they are owed a warning now, and records it so it is
   * sent once. The trip row is locked first, so a trip that is ending is not warned.
   *
   * <p>The notice is sent inside the transaction, after the record is flushed, unlike the operator
   * alerts, which are sent after the commit: if the broker refuses the notice, the record is rolled
   * back and the next check tries again. The spec accepts the two edge cases this leaves: an end
   * user with no open session loses the push (My Trip still shows the warning), and a commit that
   * fails after the send makes the next check send it again.
   */
  @Transactional
  public void warnOvertime(UUID tripId) {
    trips
        .findLockedById(tripId)
        .ifPresent(
            trip ->
                trip.dueWarning(clock.instant())
                    .ifPresent(
                        warning -> {
                          trip.warn(warning, clock.instant());
                          trips.saveAndFlush(trip);
                          notifier.overtimeWarning(
                              trip.customerId(),
                              new OvertimeWarningNotice(
                                  warning,
                                  trip.id(),
                                  trip.maxMinutes(),
                                  trip.boatType().overtimeCentsPerMinute()));
                        }));
  }

  /**
   * BR15: the ids of the trips in progress whose boat has been stationary for 5 minutes or more.
   */
  @Transactional(readOnly = true)
  public List<UUID> tripsStationaryTooLong() {
    return trips.findIdsStationarySince(clock.instant().minus(Trip.ABANDON_WARNING_AFTER));
  }

  /**
   * BR15: acts on a trip whose boat has been stationary too long. The trip row is locked first and
   * re-read, because the ids the job found may be stale by the time the check runs: a trip that
   * already ended is left alone.
   *
   * <p>Once the boat has been still for 5 minutes the end user is warned, and the notice is sent
   * inside the transaction, after the record is flushed, like {@link #warnOvertime(UUID)}: if the
   * broker refuses the notice, the record is rolled back and the next check tries again. Once it
   * has been still for 10 minutes the trip ends abandoned ({@link #endAbandonedTrip(Trip)}).
   */
  @Transactional
  public void checkAbandoned(UUID tripId) {
    trips
        .findLockedById(tripId)
        .ifPresent(
            trip -> {
              catchUpWithTheLatestReading(trip);
              trip.dueAbandonment(clock.instant())
                  .ifPresent(
                      abandonment -> {
                        if (abandonment == Abandonment.WARNING) {
                          trip.warnAbandonment(clock.instant());
                          trips.saveAndFlush(trip);
                          notifier.abandonWarning(
                              trip.customerId(),
                              new AbandonWarningNotice(
                                  trip.id(),
                                  trip.stationarySince().orElseThrow(),
                                  trip.boatType().recoveryFeeCents()));
                          return;
                        }
                        endAbandonedTrip(trip);
                      });
            });
  }

  /**
   * BR15: a reading commits before {@link StationaryBoatTracker} moves the trip's stop, in a
   * transaction of its own. The check may lock the trip in between, so it first tracks the boat's
   * latest stored position itself: a boat that has moved since is not warned nor ended, and is
   * never charged a recovery fee after it moved on.
   */
  private void catchUpWithTheLatestReading(Trip trip) {
    if (trip.status() != TripStatus.IN_PROGRESS) {
      return;
    }
    boats
        .findById(trip.boatId())
        .flatMap(Boat::status)
        .map(BoatStatus::position)
        .ifPresent(position -> trip.trackPosition(position, clock.instant()));
  }

  /**
   * BR15: ends the trip whose boat has been stationary for 10 minutes, charged until the moment it
   * stopped. At a dock the boat moors in the lowest free berth of that dock (BR20) and no recovery
   * fee is charged; with no free berth, or outside a dock, the boat waits to be recovered
   * (lifecycle transition 20). Outside a dock the recovery fee of its boat type is charged and,
   * because no lock command is sent (the simulator would answer NOT_AT_HUB), the deposit is settled
   * right here, inside the transaction. At a dock the boat is locked before the deposit is settled,
   * exactly like {@link #endCurrentTrip(String, UUID, ProblemCategory, String)}. The end user is
   * told after the transaction commits, by the {@link AbandonedTripEnded} listener.
   */
  private void endAbandonedTrip(Trip trip) {
    Boat boat = boatOf(trip);
    int holdFee = holdFeeOf(trip);
    UUID dockId = boat.status().map(BoatStatus::dockId).orElse(null);
    if (dockId == null) {
      boats.abandon(boat.id());
      trip.endAbandoned(null, holdFee, boat.type().recoveryFeeCents());
      Trip ended = trips.saveAndFlush(trip);
      deposits.settle(ended.id(), ended.priceCents());
      events.publishEvent(
          new AbandonedTripEnded(
              ended.customerId(),
              new TripEndedNotice(
                  ended.id(),
                  TripEndReason.ABANDONED,
                  ended.priceCents(),
                  boat.type().recoveryFeeCents())));
      return;
    }
    Optional<Berth> berth = firstFreeBerthAt(boat, dockId);
    Boat afterTrip;
    if (berth.isPresent()) {
      afterTrip = boats.endTrip(boat.id(), berth.get().id(), false);
      trip.endAbandoned(berth.get().id(), holdFee, TripPrice.NO_RECOVERY_FEE);
    } else {
      afterTrip = boats.abandon(boat.id());
      trip.endAbandoned(null, holdFee, TripPrice.NO_RECOVERY_FEE);
    }
    Trip ended = trips.saveAndFlush(trip);
    boatControl.lock(afterTrip.code());
    settleOrUnlockAgain(ended, afterTrip.code());
    events.publishEvent(
        new AbandonedTripEnded(
            ended.customerId(),
            new TripEndedNotice(
                ended.id(),
                TripEndReason.ABANDONED,
                ended.priceCents(),
                TripPrice.NO_RECOVERY_FEE)));
  }

  /**
   * BR14, BR15: the first free berth of the dock the boat is at, by number, that is in service and
   * free of other boats, none when the dock is at its berth limit. The dock stays locked until the
   * transaction ends, so two trips ending in it at once queue, as in {@link #endCurrentTrip}.
   */
  private Optional<Berth> firstFreeBerthAt(Boat boat, UUID dockId) {
    Optional<DockDetails> dock = docks.lockDock(dockId);
    if (dock.isEmpty() || boats.isDockFullForBoat(dock.get().dock(), boat.id())) {
      return Optional.empty();
    }
    return dock.get().berths().stream()
        .filter(Berth::inService)
        .sorted(Comparator.comparingInt(Berth::number))
        .filter(berth -> !boats.isBerthTakenByAnotherBoat(berth.id(), boat.id()))
        .findFirst();
  }

  /**
   * BR15, after the commit: the end user is told their abandoned trip ended. The price was already
   * settled inside {@link #checkAbandoned(UUID)}'s transaction, so only the notice is sent here. A
   * notice that fails is logged, never thrown: the trip has already ended.
   */
  @TransactionalEventListener(fallbackExecution = true)
  public void onAbandonedTripEnded(AbandonedTripEnded event) {
    UUID tripId = event.notice().tripId();
    try {
      notifier.tripEnded(event.customerId(), event.notice());
    } catch (RuntimeException e) {
      LOG.error("Could not tell the end user of trip {} that it ended as abandoned", tripId, e);
    }
  }

  /** BR8: the hold fee of the reservation the trip started from, none without one. */
  private int holdFeeOf(Trip trip) {
    return trip.reservationId()
        .map(id -> reservations.findById(id).orElseThrow())
        .map(Reservation::holdFeeCents)
        .orElse(TripPrice.NO_HOLD_FEE);
  }

  /**
   * BR16: the boat on a trip reported 0 % battery or a fault outside a dock (lifecycle transition
   * 21), so its trip ends now on the canal, with no berth and no towing fee. It runs inside the
   * reading's transaction, like BR10, so a failure rolls the reading, the boat change and the
   * ticket back and the next reading tries again. No lock command is sent: the boat waits for a
   * tow. The deposit is settled and the end user told only after the commit, so a rollback can no
   * longer leave a payment made for a trip that did not end.
   */
  @EventListener
  public void onBoatStateChanged(BoatStateChanged event) {
    Boat boat = event.boat();
    if (event.previousState() != BoatState.IN_USE || boat.state() != BoatState.TOW_REQUIRED) {
      return;
    }
    Optional<Trip> inProgress =
        trips.findLockedByBoatIdAndStatus(boat.id(), TripStatus.IN_PROGRESS);
    if (inProgress.isEmpty()) {
      LOG.warn("No trip in progress for boat {} that ended on the canal", boat.code());
      return;
    }
    Trip trip = inProgress.get();
    trip.endOnTheCanal(clock.instant(), holdFeeOf(trip));
    Trip ended = trips.saveAndFlush(trip);
    events.publishEvent(
        new TripEndedOnTheCanal(
            ended.customerId(),
            new TripEndedNotice(
                ended.id(), TripEndReason.of(boat.status().orElseThrow()), ended.priceCents())));
  }

  /**
   * BR16, after the commit: the trip's price is settled from the deposit, then the end user is
   * told. The gateway is never called inside the reading's transaction, so a rollback after it
   * cannot charge for a trip that did not end. Neither failure is thrown: the trip has already
   * ended, and a settlement that fails here leaves it ended and unpaid, which the operator sees in
   * the log, instead of charging a customer whose trip ended in the database's eyes only. The end
   * user is not told "you paid" when nothing was charged; My Trip and History still show the end.
   */
  @TransactionalEventListener(fallbackExecution = true)
  public void onTripEndedOnTheCanal(TripEndedOnTheCanal event) {
    // The trip identifies the end user without writing personal data to the log.
    UUID tripId = event.notice().tripId();
    boolean settled;
    try {
      settled = deposits.settleAfterCommit(tripId, event.notice().priceCents());
    } catch (RuntimeException e) {
      LOG.error("Could not settle the price of trip {} that ended on the canal", tripId, e);
      return;
    }
    if (!settled) {
      return;
    }
    try {
      notifier.tripEnded(event.customerId(), event.notice());
    } catch (RuntimeException e) {
      LOG.error("Could not tell the end user of trip {} that it ended", tripId, e);
    }
  }

  /**
   * BR14: the chosen berth is of the dock the boat is at, in service and free of other boats, and
   * the dock is below its berth limit. The dock is locked before anything reads it.
   */
  private void requireFreeBerthAtTheBoatsDock(Boat boat, UUID berthId) {
    BoatStatus status =
        boat.status().orElseThrow(() -> new TripEndRefusedException(NOT_MOORED, Optional.empty()));
    if (status.dockId() == null) {
      throw refused(NOT_MOORED, status.position());
    }
    Optional<DockDetails> dock = docks.lockDock(status.dockId());
    Position from =
        status.position() != null
            ? status.position()
            : dock.map(details -> details.dock().position()).orElse(null);
    Optional<Berth> berth =
        dock.flatMap(
            details -> details.berths().stream().filter(b -> b.id().equals(berthId)).findFirst());
    if (berth.isEmpty()) {
      throw refused(WRONG_DOCK, from);
    }
    if (!berth.get().inService()) {
      throw refused(BERTH_NOT_IN_SERVICE, from);
    }
    if (boats.isDockFullForBoat(dock.get().dock(), boat.id())) {
      throw refused(DOCK_FULL, from);
    }
    if (boats.isBerthTakenByAnotherBoat(berthId, boat.id())) {
      throw refused(BERTH_TAKEN, from);
    }
  }

  private TripEndRefusedException refused(TripEndRefusal reason, Position from) {
    return new TripEndRefusedException(
        reason, Optional.ofNullable(from).flatMap(docks::nearestDockWithFreeBerth));
  }

  private Boat boatOf(Trip trip) {
    return boats
        .findById(trip.boatId())
        .orElseThrow(() -> new BoatNotFoundException(trip.boatId()));
  }
}
