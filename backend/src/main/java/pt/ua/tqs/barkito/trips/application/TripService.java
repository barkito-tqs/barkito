package pt.ua.tqs.barkito.trips.application;

import static pt.ua.tqs.barkito.trips.application.TripEndRefusal.BERTH_NOT_IN_SERVICE;
import static pt.ua.tqs.barkito.trips.application.TripEndRefusal.BERTH_TAKEN;
import static pt.ua.tqs.barkito.trips.application.TripEndRefusal.NOT_MOORED;
import static pt.ua.tqs.barkito.trips.application.TripEndRefusal.WRONG_DOCK;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.tqs.barkito.fleet.application.BoatNotFoundException;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.application.DockService;
import pt.ua.tqs.barkito.fleet.models.Berth;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.Position;
import pt.ua.tqs.barkito.payments.application.DepositService;
import pt.ua.tqs.barkito.trips.models.Reservation;
import pt.ua.tqs.barkito.trips.models.Trip;
import pt.ua.tqs.barkito.trips.models.TripPrice;
import pt.ua.tqs.barkito.trips.models.TripStatus;
import pt.ua.tqs.barkito.trips.port.BoatControl;
import pt.ua.tqs.barkito.trips.repository.ReservationRepository;
import pt.ua.tqs.barkito.trips.repository.TripRepository;

/**
 * US-13: an end user ends their trip at a dock. The boat leaves IN_USE (BR20), the trip records the
 * berth and its price (BR11) plus the hold fee of its reservation (BR8), the boat is locked and the
 * price is settled from the deposit (US-17). All of it runs in one transaction, so when the lock
 * command or the payment gateway fails nothing is ended and the user can try again; both are safe
 * to repeat. The trip row is locked first, so two requests ending one trip (a double click, a
 * retry) end it once.
 */
@Service
public class TripService {

  private final TripRepository trips;
  private final ReservationRepository reservations;
  private final BoatService boats;
  private final DockService docks;
  private final BoatControl boatControl;
  private final DepositService deposits;
  private final Clock clock;

  public TripService(
      TripRepository trips,
      ReservationRepository reservations,
      BoatService boats,
      DockService docks,
      BoatControl boatControl,
      DepositService deposits,
      Clock clock) {
    this.trips = trips;
    this.reservations = reservations;
    this.boats = boats;
    this.docks = docks;
    this.boatControl = boatControl;
    this.deposits = deposits;
    this.clock = clock;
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
   * at a dock, and the berth must be of that dock, in service and free; otherwise nothing changes
   * and the refusal names the nearest dock with a free berth, measured from the boat, or from the
   * dock it is at.
   *
   * @throws NoTripInProgressException when the customer has no trip in progress
   * @throws TripEndRefusedException when the berth cannot take the boat
   */
  @Transactional
  public TripDetails endCurrentTrip(String customerId, UUID berthId) {
    Trip trip =
        trips
            .findLockedByCustomerIdAndStatus(customerId, TripStatus.IN_PROGRESS)
            .orElseThrow(NoTripInProgressException::new);
    Boat boat = boatOf(trip);
    requireFreeBerthAtTheBoatsDock(boat, berthId);
    Boat afterTrip = boats.endTrip(boat.id(), berthId, false);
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

  /** BR8: the hold fee of the reservation the trip started from, none without one. */
  private int holdFeeOf(Trip trip) {
    return trip.reservationId()
        .map(id -> reservations.findById(id).orElseThrow())
        .map(Reservation::holdFeeCents)
        .orElse(TripPrice.NO_HOLD_FEE);
  }

  /** BR14: the chosen berth is of the dock the boat is at, in service and free of other boats. */
  private void requireFreeBerthAtTheBoatsDock(Boat boat, UUID berthId) {
    BoatStatus status =
        boat.status().orElseThrow(() -> new TripEndRefusedException(NOT_MOORED, Optional.empty()));
    if (status.dockId() == null) {
      throw refused(NOT_MOORED, status.position());
    }
    Position from = status.position() != null ? status.position() : dockPosition(status.dockId());
    Optional<Berth> berth = docks.lockBerth(berthId);
    if (berth.isEmpty() || !berth.get().dockId().equals(status.dockId())) {
      throw refused(WRONG_DOCK, from);
    }
    if (!berth.get().inService()) {
      throw refused(BERTH_NOT_IN_SERVICE, from);
    }
    if (boats.isBerthTakenByAnotherBoat(berthId, boat.id())) {
      throw refused(BERTH_TAKEN, from);
    }
  }

  private TripEndRefusedException refused(TripEndRefusal reason, Position from) {
    return new TripEndRefusedException(
        reason, Optional.ofNullable(from).flatMap(docks::nearestDockWithFreeBerth));
  }

  private Position dockPosition(UUID dockId) {
    return docks.findById(dockId).map(details -> details.dock().position()).orElse(null);
  }

  private Boat boatOf(Trip trip) {
    return boats
        .findById(trip.boatId())
        .orElseThrow(() -> new BoatNotFoundException(trip.boatId()));
  }
}
