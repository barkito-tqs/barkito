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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.tqs.barkito.accounts.application.CustomerService;
import pt.ua.tqs.barkito.accounts.models.ReserveOrUnlockRefusedException;
import pt.ua.tqs.barkito.fleet.application.BoatNotFoundException;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.maintenance.models.OperatingHours;
import pt.ua.tqs.barkito.trips.models.CustomerProfile;
import pt.ua.tqs.barkito.trips.models.Reservation;
import pt.ua.tqs.barkito.trips.models.ReservationStatus;
import pt.ua.tqs.barkito.trips.port.CustomerProfiles;
import pt.ua.tqs.barkito.trips.repository.ReservationRepository;

/** US-10: an end user reserves a boat. */
@Service
public class ReservationService {

  /** BR9: two reservations that expire within 24 hours block new ones until 00:00. */
  static final Duration EXPIRY_BLOCK_WINDOW = Duration.ofHours(24);

  /** The unique index that holds one ACTIVE reservation per customer (BR3). */
  private static final String ONE_ACTIVE_PER_CUSTOMER = "reservation_one_active_per_customer";

  /** BR6: the boats operate 08:00 to 22:00 until the client sets other hours (US-26). */
  private static final OperatingHours HOURS = OperatingHours.DEFAULT;

  /** BR6: the last minute a reservation is accepted, so its hold ends by closing time (21:45). */
  static final LocalTime LAST_RESERVATION = HOURS.closesAt().minus(Reservation.HOLD);

  private final ReservationRepository reservations;
  private final BoatService boats;
  private final CustomerProfiles profiles;
  private final CustomerService customers;
  private final Clock clock;

  public ReservationService(
      ReservationRepository reservations,
      BoatService boats,
      CustomerProfiles profiles,
      CustomerService customers,
      Clock clock) {
    this.reservations = reservations;
    this.boats = boats;
    this.profiles = profiles;
    this.customers = customers;
    this.clock = clock;
  }

  /**
   * Reserves the boat for the customer, checking first the current state (409) and then the rules
   * about the customer and the time (422), always in this order. The database guards the races: a
   * unique index lets a customer hold one ACTIVE reservation (BR3), and the boat itself is changed
   * through {@link BoatService#reserve}, which lets only one of several simultaneous reservations
   * of the same boat through (SLO4). Both changes are in one transaction, so a refusal by either
   * guard leaves no trace of the other.
   */
  @Transactional
  public Reservation reserve(String customerId, UUID boatId) {
    Boat boat = boats.findById(boatId).orElseThrow(() -> new BoatNotFoundException(boatId));
    if (!boat.isBookable()) {
      throw new BoatNotBookableException(boat.code());
    }
    if (reservations.findByCustomerIdAndStatus(customerId, ReservationStatus.ACTIVE).isPresent()) {
      throw new ActiveBoatExistsException();
    }
    Instant now = clock.instant();
    ZonedDateTime localNow = now.atZone(clock.getZone());
    checkPayment(customerId);
    CustomerProfile profile = profiles.profileOf(customerId);
    checkExpiredReservations(customerId, localNow.toLocalDate());
    checkHours(localNow.toLocalTime());
    checkAge(profile, boat.type(), localNow.toLocalDate());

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

  /** The customer's active reservation, if any. */
  @Transactional(readOnly = true)
  public Optional<Reservation> current(String customerId) {
    return reservations.findByCustomerIdAndStatus(customerId, ReservationStatus.ACTIVE);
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
