package pt.ua.tqs.barkito.trips.application;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.tqs.barkito.accounts.application.CustomerService;
import pt.ua.tqs.barkito.accounts.models.ReserveOrUnlockRefusedException;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.application.DockService;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.payments.application.DepositService;
import pt.ua.tqs.barkito.rules.application.RulesService;
import pt.ua.tqs.barkito.rules.models.OperatingHours;
import pt.ua.tqs.barkito.rules.models.RulesOfUse;
import pt.ua.tqs.barkito.trips.models.Reservation;
import pt.ua.tqs.barkito.trips.models.ReservationExpiredException;
import pt.ua.tqs.barkito.trips.models.ReservationStatus;
import pt.ua.tqs.barkito.trips.models.Trip;
import pt.ua.tqs.barkito.trips.models.TripStatus;
import pt.ua.tqs.barkito.trips.port.BoatControl;
import pt.ua.tqs.barkito.trips.port.CustomerProfiles;
import pt.ua.tqs.barkito.trips.repository.ReservationRepository;
import pt.ua.tqs.barkito.trips.repository.TripRepository;

/**
 * US-12: an end user at the boat unlocks it with the code below its QR code, which starts a trip.
 * The boat is either the one they reserved, whose hold fee is added to the trip (BR8), or a
 * bookable boat, for which BR1, BR2, BR3, BR5 and BR6 apply. Checks run first, the current state
 * (409) before the rules (422); then the deposit is held (BR13) and the boat is unlocked through
 * {@link BoatControl}, addressed by its boat code. Everything runs in one transaction: when the
 * boat does not open, the deposit is released and nothing else is kept.
 */
@Service
public class UnlockService {

  /** The unique index that holds one trip in progress per customer (BR3). */
  static final String ONE_TRIP_IN_PROGRESS_PER_CUSTOMER = "trip_one_in_progress_per_customer";

  /** Releases the whole deposit of a trip that never started. */
  private static final int NOTHING_DUE = 0;

  private final BoatService boats;
  private final DockService docks;
  private final ReservationRepository reservations;
  private final ReservationService reservationService;
  private final TripRepository trips;
  private final CustomerService customers;
  private final CustomerProfiles profiles;
  private final DepositService deposits;
  private final BoatControl boatControl;
  private final RulesService rulesOfUse;
  private final UnlockAttempts attempts;
  private final Clock clock;

  // S107: one collaborator per step of the unlock. S9352: MqttBoatControl and SimulatedBoatControl
  // never exist together, as each is @ConditionalOnProperty on barkito.mqtt.enabled.
  @SuppressWarnings({"java:S107", "java:S9352"})
  public UnlockService(
      BoatService boats,
      DockService docks,
      ReservationRepository reservations,
      ReservationService reservationService,
      TripRepository trips,
      CustomerService customers,
      CustomerProfiles profiles,
      DepositService deposits,
      BoatControl boatControl,
      RulesService rulesOfUse,
      UnlockAttempts attempts,
      Clock clock) {
    this.boats = boats;
    this.docks = docks;
    this.reservations = reservations;
    this.reservationService = reservationService;
    this.trips = trips;
    this.customers = customers;
    this.profiles = profiles;
    this.deposits = deposits;
    this.boatControl = boatControl;
    this.rulesOfUse = rulesOfUse;
    this.attempts = attempts;
    this.clock = clock;
  }

  /**
   * Unlocks the boat with this unlock code for the customer, with this many people on board.
   *
   * <p>A reservation found expired here is expired and kept, so the transaction does not roll back
   * on {@link ReservationExpiredException} (BR8).
   *
   * @throws TooManyUnlockAttemptsException when the account typed too many invalid codes (429)
   * @throws UnknownUnlockCodeException when no boat has the code (404)
   * @throws NotTheReservedBoatException when they reserved another boat (409)
   * @throws BoatReservedException when another user reserved the boat (409)
   * @throws ReservationExpiredException when the customer's reservation of it just expired (409)
   * @throws BoatNotBookableException when the boat is neither theirs nor bookable (409)
   * @throws ActiveBoatExistsException when the customer already has a boat (BR3, 409)
   * @throws ReservationNotActiveException when their reservation ended meanwhile (409)
   * @throws UnlockRefusedException when a rule refuses it (BR1, BR2, BR4, BR6; 422)
   */
  @Transactional(noRollbackFor = ReservationExpiredException.class)
  public TripDetails unlock(String customerId, String unlockCode, int passengers) {
    attempts.requireCanTry(customerId);
    Boat boat =
        boats
            .findByUnlockCode(unlockCode.trim())
            .orElseThrow(
                () -> {
                  attempts.recordInvalidCode(customerId);
                  return new UnknownUnlockCodeException();
                });
    customers.lockAccount(customerId);
    rejectWhenOnATrip(customerId);
    Instant now = clock.instant();
    rejectWhenHoldingAnotherReservation(customerId, boat, now);
    Optional<Reservation> own = ownReservation(customerId, boat, now);
    if (own.isEmpty() && !boat.isBookable()) {
      throw new BoatNotBookableException();
    }
    RulesOfUse rules = rulesOfUse.current();
    checkRules(customerId, boat.type(), passengers, own.isPresent(), now, rules);

    own.ifPresent(reservation -> convert(reservation, now));
    // Read before the unlock, which frees the berth the boat leaves (BRK-2874).
    UUID startDock = boat.berthId().flatMap(docks::dockOfBerth).orElse(null);
    Boat unlocked = boats.unlock(boat.id());
    Trip trip =
        startTrip(customerId, unlocked, own, now, passengers, rules.maxTripMinutes(), startDock);
    deposits.hold(customerId, trip.id(), unlocked.type());
    sendUnlock(trip, unlocked.code());
    return new TripDetails(trip, unlocked);
  }

  /**
   * The customer's active reservation of this boat, if the boat is RESERVED for them. A boat
   * reserved by someone else is refused; the customer's reservation whose hold is over expires now
   * (BR8) and the unlock is refused.
   */
  private Optional<Reservation> ownReservation(String customerId, Boat boat, Instant now) {
    if (boat.state() != BoatState.RESERVED) {
      return Optional.empty();
    }
    Reservation reservation =
        reservations.findByBoatIdAndStatus(boat.id(), ReservationStatus.ACTIVE).stream()
            .findFirst()
            .orElseThrow(BoatNotBookableException::new);
    if (!reservation.customerId().equals(customerId)) {
      throw new BoatReservedException();
    }
    if (reservation.isDue(now)) {
      reservationService.expire(reservation.id());
      throw new ReservationExpiredException(reservation.id());
    }
    return Optional.of(reservation);
  }

  /**
   * BR3: a user who reserved another boat is told to use the code of that one, before anything is
   * said about the boat behind this code. A reservation of another boat whose hold is over expires
   * now (BR8), as when reserving, so it does not block the unlock while the expiry job has not run
   * yet.
   */
  private void rejectWhenHoldingAnotherReservation(String customerId, Boat boat, Instant now) {
    reservations
        .findByCustomerIdAndStatus(customerId, ReservationStatus.ACTIVE)
        .filter(reservation -> !reservation.boatId().equals(boat.id()))
        .filter(reservation -> !expiredNow(reservation, now))
        .ifPresent(
            reservation -> {
              throw new NotTheReservedBoatException();
            });
  }

  /**
   * BR3: a user on a trip hears about that trip first, before anything is said about the boat
   * behind this code.
   */
  private void rejectWhenOnATrip(String customerId) {
    if (trips.findByCustomerIdAndStatus(customerId, TripStatus.IN_PROGRESS).isPresent()) {
      throw new ActiveBoatExistsException();
    }
  }

  private boolean expiredNow(Reservation reservation, Instant now) {
    if (!reservation.isDue(now)) {
      return false;
    }
    reservationService.expire(reservation.id());
    return true;
  }

  /** BR2, BR4 and BR6 always; BR1 only without a reservation, as reserving checked it. */
  private void checkRules(
      String customerId,
      BoatType type,
      int passengers,
      boolean reserved,
      Instant now,
      RulesOfUse rules) {
    try {
      customers.requireCanReserveOrUnlock(customerId);
    } catch (ReserveOrUnlockRefusedException e) {
      throw new UnlockRefusedException("BR2", e.getMessage());
    }
    ZonedDateTime localNow = now.atZone(clock.getZone());
    if (!reserved
        && profiles.profileOf(customerId).ageOn(localNow.toLocalDate())
            < rules.minDriverAge(type)) {
      throw new UnlockRefusedException(
          "BR1",
          "You must be at least %d to unlock a %s boat."
              .formatted(rules.minDriverAge(type), type.name()));
    }
    if (passengers > type.capacity()) {
      throw new UnlockRefusedException(
          "BR4", "A %s boat carries at most %d people.".formatted(type.name(), type.capacity()));
    }
    LocalTime minute = localNow.toLocalTime().truncatedTo(ChronoUnit.MINUTES);
    OperatingHours hours = rules.operatingHours();
    if (minute.isBefore(hours.opensAt()) || !minute.isBefore(hours.closesAt())) {
      throw new UnlockRefusedException(
          "BR6",
          "Boats are unlocked from %s until %s.".formatted(hours.opensAt(), hours.closesAt()));
    }
  }

  /**
   * BR8: the reservation becomes the trip, and its hold fee is charged with the trip.
   *
   * @throws ReservationNotActiveException when the reservation ended meanwhile (409)
   */
  private void convert(Reservation reservation, Instant now) {
    reservation.convert(now);
    try {
      reservations.saveAndFlush(reservation);
    } catch (OptimisticLockingFailureException e) {
      // A cancel or the expiry ended it since it was read, so there is nothing to unlock with.
      throw new ReservationNotActiveException();
    }
  }

  private Trip startTrip(
      String customerId,
      Boat boat,
      Optional<Reservation> own,
      Instant now,
      int passengers,
      int maxMinutes,
      UUID startDock) {
    Trip trip =
        own.map(reservation -> Trip.start(reservation, now, maxMinutes, passengers, startDock))
            .orElseGet(
                () ->
                    Trip.start(
                        customerId,
                        boat.id(),
                        boat.type(),
                        now,
                        maxMinutes,
                        passengers,
                        startDock));
    try {
      return trips.saveAndFlush(trip);
    } catch (DataIntegrityViolationException e) {
      if (violatesOneTripInProgress(e)) {
        throw new ActiveBoatExistsException();
      }
      throw e;
    }
  }

  /**
   * Sends the unlock command. A boat that does not open, refusing or not answering, starts no trip:
   * its deposit is released before the transaction rolls back, so nothing is charged.
   */
  private void sendUnlock(Trip trip, String boatCode) {
    try {
      boatControl.unlock(boatCode);
    } catch (RuntimeException notUnlocked) {
      UUID tripId = trip.id();
      try {
        deposits.settle(tripId, NOTHING_DUE);
      } catch (RuntimeException releaseFailed) {
        notUnlocked.addSuppressed(releaseFailed);
      }
      throw notUnlocked;
    }
  }

  private static boolean violatesOneTripInProgress(DataIntegrityViolationException e) {
    for (Throwable cause = e; cause != null; cause = cause.getCause()) {
      if (cause instanceof ConstraintViolationException violation) {
        return ONE_TRIP_IN_PROGRESS_PER_CUSTOMER.equals(violation.getConstraintName());
      }
    }
    return false;
  }
}
