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
import org.springframework.stereotype.Service;
import pt.ua.tqs.barkito.accounts.application.CustomerService;
import pt.ua.tqs.barkito.accounts.models.ReserveOrUnlockRefusedException;
import pt.ua.tqs.barkito.fleet.application.BoatNotFoundException;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.maintenance.models.OperatingHours;
import pt.ua.tqs.barkito.trips.models.CustomerProfile;
import pt.ua.tqs.barkito.trips.models.Reservation;
import pt.ua.tqs.barkito.trips.port.CustomerProfiles;
import pt.ua.tqs.barkito.trips.repository.ReservationRepository;

/** US-10: an end user reserves a boat. */
@Service
public class ReservationService {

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
   * about the customer and the time (422), always in this order. The method is {@code synchronized}
   * so one customer cannot reserve two boats at once (BR3); the boat itself is changed through
   * {@link BoatService#reserve}, which lets only one of several simultaneous reservations of the
   * same boat through (SLO4).
   */
  public synchronized Reservation reserve(String customerId, UUID boatId) {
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

    Boat reserved = boats.reserve(boatId);
    return reservations.save(Reservation.start(customerId, reserved.id(), reserved.type(), now));
  }

  /** The customer's active reservation, if any. */
  public Optional<Reservation> current(String customerId) {
    return reservations.findActiveByCustomer(customerId);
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
