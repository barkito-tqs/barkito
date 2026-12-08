package pt.ua.tqs.barkito.trips.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.tqs.barkito.accounts.application.CustomerService;
import pt.ua.tqs.barkito.accounts.models.ReserveOrUnlockRefusedException;
import pt.ua.tqs.barkito.fleet.application.BoatNotFoundException;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStateChanged;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.payments.application.HoldFeeService;
import pt.ua.tqs.barkito.rules.application.RulesService;
import pt.ua.tqs.barkito.rules.models.RulesOfUse;
import pt.ua.tqs.barkito.trips.models.CustomerProfile;
import pt.ua.tqs.barkito.trips.models.Reservation;
import pt.ua.tqs.barkito.trips.models.ReservationEndReason;
import pt.ua.tqs.barkito.trips.models.ReservationEnded;
import pt.ua.tqs.barkito.trips.models.ReservationStatus;
import pt.ua.tqs.barkito.trips.models.TripStatus;
import pt.ua.tqs.barkito.trips.port.CustomerProfiles;
import pt.ua.tqs.barkito.trips.repository.ReservationRepository;
import pt.ua.tqs.barkito.trips.repository.TripRepository;

/** US-10: an end user reserves a boat. */
/**
 * US-10 and US-11: an end user reserves a boat, cancels the reservation, or lets it expire; a fault
 * on the reserved boat cancels it with no fee (BR8–BR10). Every change runs in one transaction with
 * the boat it touches, and the row versions of the reservation and of the boat let only one of a
 * cancel, the expiry and a fault end the same reservation.
 */
@Service
public class ReservationService {

  /** BR9: two reservations that expire within 24 hours block new ones until 00:00. */
  static final Duration EXPIRY_BLOCK_WINDOW = Duration.ofHours(24);

  /** The unique index that holds one ACTIVE reservation per customer (BR3). */
  private static final String ONE_ACTIVE_PER_CUSTOMER = "reservation_one_active_per_customer";

  private final ReservationRepository reservations;
  private final BoatService boats;
  private final CustomerProfiles profiles;
  private final CustomerService customers;
  private final HoldFeeService holdFees;
  private final TripRepository trips;
  private final Clock clock;
  private final ApplicationEventPublisher events;
  private final RulesService rulesOfUse;

  public ReservationService(
      ReservationRepository reservations,
      BoatService boats,
      CustomerProfiles profiles,
      CustomerService customers,
      HoldFeeService holdFees,
      TripRepository trips,
      Clock clock,
      ApplicationEventPublisher events,
      RulesService rulesOfUse) {
    this.reservations = reservations;
    this.boats = boats;
    this.profiles = profiles;
    this.customers = customers;
    this.holdFees = holdFees;
    this.trips = trips;
    this.clock = clock;
    this.events = events;
    this.rulesOfUse = rulesOfUse;
  }

  /**
   * Reserves the boat for the customer, checking first the current state (409) and then the rules
   * about the customer and the time (422), always in this order. BR3: a customer with an active
   * reservation or a trip in progress is refused; the account is locked first, so a reservation and
   * an unlock of the same account queue (US-12). The database guards the races: a unique index lets
   * a customer hold one ACTIVE reservation, and the boat itself is changed through {@link
   * BoatService#reserve}, which lets only one of several simultaneous reservations of the same boat
   * through (SLO4). Both changes are in one transaction, so a refusal by either guard leaves no
   * trace of the other. The customer's reservation whose hold is over expires first, so they can
   * reserve again without waiting for the expiry job (BR8, BR9).
   */
  @Transactional
  public Reservation reserve(String customerId, UUID boatId) {
    customers.lockAccount(customerId);
    expireIfDue(customerId);
    Boat boat = boats.findById(boatId).orElseThrow(() -> new BoatNotFoundException(boatId));
    if (!boat.isBookable()) {
      throw new BoatNotBookableException(boat.code());
    }
    if (reservations.findByCustomerIdAndStatus(customerId, ReservationStatus.ACTIVE).isPresent()
        || trips.findByCustomerIdAndStatus(customerId, TripStatus.IN_PROGRESS).isPresent()) {
      throw new ActiveBoatExistsException();
    }
    Instant now = clock.instant();
    ZonedDateTime localNow = now.atZone(clock.getZone());
    checkPayment(customerId);
    CustomerProfile profile = profiles.profileOf(customerId);
    checkExpiredReservations(customerId, localNow.toLocalDate());
    RulesOfUse rules = rulesOfUse.current();
    checkHours(localNow.toLocalTime(), rules);
    checkAge(profile, boat.type(), localNow.toLocalDate(), rules);

    Boat reserved = boats.reserve(boatId);
    try {
      return reservations.saveAndFlush(
          Reservation.start(customerId, reserved.id(), reserved.type(), now));
    } catch (DataIntegrityViolationException e) {
      if (violatesOneActivePerCustomer(e)) {
        throw new ActiveBoatExistsException();
      }
      throw e;
    }
  }

  /**
   * Whether the violated constraint is the BR3 index. Hibernate reads the constraint name from the
   * database's error, so this does not depend on the wording or the language of its message.
   */
  private static boolean violatesOneActivePerCustomer(DataIntegrityViolationException e) {
    for (Throwable cause = e; cause != null; cause = cause.getCause()) {
      if (cause instanceof ConstraintViolationException violation) {
        return ONE_ACTIVE_PER_CUSTOMER.equals(violation.getConstraintName());
      }
    }
    return false;
  }

  /** The customer's active reservation, if any, after expiring it when its hold is over. */
  @Transactional
  public Optional<Reservation> current(String customerId) {
    expireIfDue(customerId);
    return reservations.findByCustomerIdAndStatus(customerId, ReservationStatus.ACTIVE);
  }

  /** The customer's latest reservation in any status, after expiring a due one (US-11). */
  @Transactional
  public Optional<Reservation> latest(String customerId) {
    expireIfDue(customerId);
    return reservations.findFirstByCustomerIdOrderByStartedAtDesc(customerId);
  }

  /**
   * US-11: the customer cancels their active reservation and pays the started minutes of hold
   * (BR8); from the expiry on it expires instead. Another customer's reservation is not found, and
   * one that a concurrent expiry or fault ended first is refused.
   */
  @Transactional
  public Reservation cancel(String customerId, UUID reservationId) {
    Reservation reservation =
        reservations
            .findById(reservationId)
            .filter(r -> r.customerId().equals(customerId))
            .orElseThrow(() -> new ReservationNotFoundException(reservationId));
    if (reservation.status() != ReservationStatus.ACTIVE) {
      throw new ReservationNotActiveException();
    }
    reservation.cancel(clock.instant());
    try {
      return finish(reservation);
    } catch (OptimisticLockingFailureException e) {
      throw new ReservationNotActiveException();
    }
  }

  /** BR8: the ids of the active reservations whose hold is over, for the expiry job. */
  @Transactional(readOnly = true)
  public List<UUID> dueReservations() {
    return reservations
        .findByStatusAndExpiresAtLessThanEqual(ReservationStatus.ACTIVE, clock.instant())
        .stream()
        .map(Reservation::id)
        .toList();
  }

  /**
   * BR8: expires the reservation if it is still active and its hold is over, in a transaction of
   * its own, so one failure does not stop the expiry of the others.
   */
  @Transactional
  public Optional<Reservation> expire(UUID reservationId) {
    return reservations
        .findById(reservationId)
        .filter(reservation -> reservation.isDue(clock.instant()))
        .map(
            reservation -> {
              reservation.expire();
              return finish(reservation);
            });
  }

  /**
   * BR10: a fault took a RESERVED boat to REPAIR_REQUIRED (transition 17), so its reservation is
   * cancelled with no fee. It runs inside the transaction of the boat's change, so a failure rolls
   * the reading back and the fleet tries it again.
   */
  @EventListener
  public void onBoatStateChanged(BoatStateChanged event) {
    Boat boat = event.boat();
    if (event.previousState() != BoatState.RESERVED || boat.state() != BoatState.REPAIR_REQUIRED) {
      return;
    }
    Instant now = clock.instant();
    for (Reservation reservation :
        reservations.findByBoatIdAndStatus(boat.id(), ReservationStatus.ACTIVE)) {
      reservation.cancelForFault(now);
      finish(reservation);
    }
  }

  private void expireIfDue(String customerId) {
    reservations
        .findByCustomerIdAndStatus(customerId, ReservationStatus.ACTIVE)
        .filter(reservation -> reservation.isDue(clock.instant()))
        .ifPresent(
            reservation -> {
              reservation.expire();
              finish(reservation);
            });
  }

  /**
   * Stores the ended reservation, records its hold fee for payments to charge (US-19), frees its
   * boat unless a fault took it to repair, and announces the end. The boat is freed only while it
   * is still RESERVED: a refused change inside the transaction would roll back the whole end.
   */
  private Reservation finish(Reservation ended) {
    Reservation saved = reservations.saveAndFlush(ended);
    holdFees.recordPending(saved.id(), saved.customerId(), saved.holdFeeCents());
    if (saved.endReason() != ReservationEndReason.BOAT_FAULT) {
      boats
          .findById(saved.boatId())
          .filter(boat -> boat.state() == BoatState.RESERVED)
          .ifPresent(boat -> boats.release(boat.id()));
    }
    events.publishEvent(ReservationEnded.of(saved));
    return saved;
  }

  /** BR2: a valid payment method and no debt, as the customer's account decides (US-16). */
  private void checkPayment(String customerId) {
    try {
      customers.requireCanReserveOrUnlock(customerId);
    } catch (ReserveOrUnlockRefusedException e) {
      throw new ReservationRefusedException("BR2", e.getMessage());
    }
  }

  /**
   * BR9: blocked when the two most recent expired reservations ended within 24 hours of each other
   * and the latest ended today; the block lasts until the next 00:00.
   */
  private void checkExpiredReservations(String customerId, LocalDate today) {
    List<Reservation> expired =
        reservations.findByCustomerIdAndStatusOrderByEndedAtDesc(
            customerId, ReservationStatus.EXPIRED);
    if (expired.size() < 2) {
      return;
    }
    Instant latest = expired.get(0).endedAt();
    Instant previous = expired.get(1).endedAt();
    boolean withinWindow = Duration.between(previous, latest).compareTo(EXPIRY_BLOCK_WINDOW) <= 0;
    boolean latestToday = latest.atZone(clock.getZone()).toLocalDate().equals(today);
    if (withinWindow && latestToday) {
      throw new ReservationRefusedException(
          "BR9",
          "Two of your reservations expired within 24 hours; you can reserve again at 00:00.");
    }
  }

  /**
   * BR6: from the opening time the client set up to and including the last reservation minute, one
   * hold before closing (21:45 with the default hours).
   */
  private static void checkHours(LocalTime time, RulesOfUse rules) {
    LocalTime minute = time.truncatedTo(ChronoUnit.MINUTES);
    LocalTime opensAt = rules.operatingHours().opensAt();
    LocalTime lastReservation = rules.lastReservationAt();
    if (minute.isBefore(opensAt) || minute.isAfter(lastReservation)) {
      throw new ReservationRefusedException(
          "BR6", "Reservations are accepted from %s to %s.".formatted(opensAt, lastReservation));
    }
  }

  /** BR1: the customer is at least the minimum age the client set for the boat type, today. */
  private static void checkAge(
      CustomerProfile profile, BoatType type, LocalDate today, RulesOfUse rules) {
    int minimumAge = rules.minDriverAge(type);
    if (profile.ageOn(today) < minimumAge) {
      throw new ReservationRefusedException(
          "BR1",
          "You must be at least %d to reserve a %s boat.".formatted(minimumAge, type.name()));
    }
  }
}
