package pt.ua.tqs.barkito.trips.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import pt.ua.tqs.barkito.accounts.application.CustomerService;
import pt.ua.tqs.barkito.accounts.models.ReserveOrUnlockRefusedException;
import pt.ua.tqs.barkito.fleet.application.BoatNotFoundException;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStateChanged;
import pt.ua.tqs.barkito.fleet.models.BoatTransitionRefusedException;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.maintenance.models.OperatingHours;
import pt.ua.tqs.barkito.trips.models.CustomerProfile;
import pt.ua.tqs.barkito.trips.models.Reservation;
import pt.ua.tqs.barkito.trips.models.ReservationEndReason;
import pt.ua.tqs.barkito.trips.models.ReservationEnded;
import pt.ua.tqs.barkito.trips.models.ReservationStatus;
import pt.ua.tqs.barkito.trips.port.CustomerProfiles;
import pt.ua.tqs.barkito.trips.repository.ReservationRepository;

/**
 * US-10 and US-11: an end user reserves a boat, cancels the reservation, or lets it expire; a fault
 * on the reserved boat cancels it with no fee (BR8–BR10).
 *
 * <p>Locking: the fleet publishes boat changes to {@link #onBoatStateChanged} while holding its own
 * lock, so this service never calls {@link BoatService} while holding its lock. Only the checks of
 * {@link #reserve} run under this service's lock (BR3); ending a reservation is an atomic {@link
 * ReservationRepository#replace}, so a cancel, the expiry and a fault cannot all end the same one.
 */
@Service
public class ReservationService {

  private static final Logger LOG = LoggerFactory.getLogger(ReservationService.class);

  /** BR9: two reservations that expire within 24 hours block new ones until 00:00. */
  static final Duration EXPIRY_BLOCK_WINDOW = Duration.ofHours(24);

  /** BR6: the boats operate 08:00 to 22:00 until the client sets other hours (US-26). */
  private static final OperatingHours HOURS = OperatingHours.DEFAULT;

  /** BR6: the last minute a reservation is accepted, so its hold ends by closing time (21:45). */
  static final LocalTime LAST_RESERVATION = HOURS.closesAt().minus(Reservation.HOLD);

  private final ReservationRepository reservations;
  private final BoatService boats;
  private final CustomerProfiles profiles;
  private final CustomerService customers;
  private final Clock clock;
  private final ApplicationEventPublisher events;

  /**
   * Reservations stored but whose boat is not RESERVED yet. Cancelling, the expiry and the fault
   * listener leave them alone, so a boat is never released or kept for a reservation that is still
   * being made; {@link #reserve} settles them once the fleet answers.
   */
  private final Set<UUID> pending = ConcurrentHashMap.newKeySet();

  public ReservationService(
      ReservationRepository reservations,
      BoatService boats,
      CustomerProfiles profiles,
      CustomerService customers,
      Clock clock,
      ApplicationEventPublisher events) {
    this.reservations = reservations;
    this.boats = boats;
    this.profiles = profiles;
    this.customers = customers;
    this.clock = clock;
    this.events = events;
  }

  /**
   * Reserves the boat for the customer, checking first the current state (409) and then the rules
   * about the customer and the time (422), always in this order. The checks and the new ACTIVE
   * reservation are taken under this service's lock, so one customer cannot reserve two boats at
   * once (BR3). The boat changes afterwards, outside the lock, through {@link BoatService#reserve},
   * which lets only one of several simultaneous reservations of the same boat through (SLO4); the
   * reservation of a refused one is removed. Storing the reservation first means a fault reported
   * as soon as the boat is RESERVED always finds it (BR10). Due reservations expire first, so the
   * user can reserve again as soon as their hold is over, without waiting for the expiry job.
   */
  public Reservation reserve(String customerId, UUID boatId) {
    expireDue();
    Reservation reservation = hold(customerId, boatId);
    try {
      boats.reserve(boatId);
    } catch (RuntimeException e) {
      pending.remove(reservation.id());
      reservations.delete(reservation.id());
      throw e;
    }
    pending.remove(reservation.id());
    endIfTheBoatFailedMeanwhile(reservation);
    return reservations.findById(reservation.id()).orElse(reservation);
  }

  /** BR10: a fault while the boat was being reserved was skipped by the listener; end it now. */
  private void endIfTheBoatFailedMeanwhile(Reservation reservation) {
    boolean broken =
        boats
            .findById(reservation.boatId())
            .filter(boat -> boat.state() == BoatState.REPAIR_REQUIRED)
            .isPresent();
    if (broken) {
      endForFault(reservation, clock.instant());
    }
  }

  private void endForFault(Reservation reservation, Instant now) {
    Reservation ended = reservation.cancelForFault(now);
    if (reservations.replace(reservation, ended)) {
      finish(ended);
    }
  }

  private synchronized Reservation hold(String customerId, UUID boatId) {
    Boat boat = boats.findById(boatId).orElseThrow(() -> new BoatNotFoundException(boatId));
    if (!boat.isBookable()) {
      throw new BoatNotBookableException(boat.code());
    }
    if (reservations.findActiveByCustomer(customerId).isPresent()) {
      throw new ActiveBoatExistsException();
    }
    Instant now = clock.instant();
    ZonedDateTime localNow = now.atZone(clock.getZone());
    checkPayment(customerId);
    CustomerProfile profile = profiles.profileOf(customerId);
    checkExpiredReservations(customerId, localNow.toLocalDate());
    checkHours(localNow.toLocalTime());
    checkAge(profile, boat.type(), localNow.toLocalDate());
    Reservation reservation = Reservation.start(customerId, boat.id(), boat.type(), now);
    pending.add(reservation.id());
    return reservations.save(reservation);
  }

  /** The customer's active reservation, if any, after expiring the ones whose hold is over. */
  public Optional<Reservation> current(String customerId) {
    expireDue();
    return reservations.findActiveByCustomer(customerId);
  }

  /** The customer's latest reservation in any state, after expiring the due ones (US-11). */
  public Optional<Reservation> latest(String customerId) {
    expireDue();
    return reservations.findLatestByCustomer(customerId);
  }

  /**
   * US-11: the customer cancels their active reservation and pays the started minutes of hold
   * (BR8); from the expiry on it expires instead. Another customer's reservation is not found.
   */
  public Reservation cancel(String customerId, UUID reservationId) {
    Reservation reservation =
        reservations
            .findById(reservationId)
            .filter(r -> r.customerId().equals(customerId))
            .orElseThrow(() -> new ReservationNotFoundException(reservationId));
    if (reservation.status() != ReservationStatus.ACTIVE) {
      throw new ReservationNotActiveException();
    }
    if (pending.contains(reservation.id())) {
      throw new ReservationPendingException();
    }
    Reservation ended = reservation.cancel(clock.instant());
    if (!reservations.replace(reservation, ended)) {
      throw new ReservationNotActiveException();
    }
    finish(ended);
    return ended;
  }

  /** BR8: expires every reservation whose hold is over; returns the ones it expired. */
  public List<Reservation> expireDue() {
    Instant now = clock.instant();
    List<Reservation> expired = new ArrayList<>();
    for (Reservation reservation : reservations.findActive()) {
      if (reservation.isDue(now) && !pending.contains(reservation.id())) {
        Reservation ended = reservation.expire();
        if (reservations.replace(reservation, ended)) {
          finish(ended);
          expired.add(ended);
        }
      }
    }
    return expired;
  }

  /**
   * BR10: a fault took a RESERVED boat to REPAIR_REQUIRED (transition 17), so its reservation is
   * cancelled with no fee. Runs inside the fleet's change; a failure is logged, not thrown, so it
   * never fails the telemetry reading that already happened.
   */
  @EventListener
  public void onBoatStateChanged(BoatStateChanged event) {
    Boat boat = event.boat();
    if (event.previousState() != BoatState.RESERVED || boat.state() != BoatState.REPAIR_REQUIRED) {
      return;
    }
    try {
      Instant now = clock.instant();
      for (Reservation reservation : reservations.findActiveByBoat(boat.id())) {
        if (!pending.contains(reservation.id())) {
          endForFault(reservation, now);
        }
      }
    } catch (RuntimeException e) {
      LOG.error("Could not cancel the reservation of boat {} after a fault", boat.code(), e);
    }
  }

  /**
   * Frees the boat, unless a fault already took it to repair, and announces the fee. A boat that
   * cannot be freed (it already left RESERVED, or the fleet failed) is logged: the reservation has
   * ended either way, so its fee is still announced for payments (US-19).
   */
  private void finish(Reservation ended) {
    if (ended.endReason() != ReservationEndReason.BOAT_FAULT) {
      try {
        boats.release(ended.boatId());
      } catch (BoatTransitionRefusedException e) {
        LOG.warn(
            "Reservation {} ended but its boat was not released: {}", ended.id(), e.getMessage());
      } catch (RuntimeException e) {
        LOG.error("Reservation {} ended but releasing its boat failed", ended.id(), e);
      }
    }
    events.publishEvent(ReservationEnded.of(ended));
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
    List<Reservation> expired = reservations.findExpiredByCustomer(customerId);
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

  /** BR6: from opening time up to and including the minute 21:45. */
  private static void checkHours(LocalTime time) {
    LocalTime minute = time.truncatedTo(ChronoUnit.MINUTES);
    if (minute.isBefore(HOURS.opensAt()) || minute.isAfter(LAST_RESERVATION)) {
      throw new ReservationRefusedException(
          "BR6",
          "Reservations are accepted from %s to %s.".formatted(HOURS.opensAt(), LAST_RESERVATION));
    }
  }

  /** BR1: the customer is at least the minimum age of the boat type today. */
  private static void checkAge(CustomerProfile profile, BoatType type, LocalDate today) {
    if (profile.ageOn(today) < type.minimumAge()) {
      throw new ReservationRefusedException(
          "BR1",
          "You must be at least %d to reserve a %s boat."
              .formatted(type.minimumAge(), type.name()));
    }
  }
}
