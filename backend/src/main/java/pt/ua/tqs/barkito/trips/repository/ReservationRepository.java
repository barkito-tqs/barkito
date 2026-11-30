package pt.ua.tqs.barkito.trips.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import pt.ua.tqs.barkito.trips.models.Reservation;

/** Stores reservations; the in-memory implementation is replaced by Spring Data JPA in BRK-413. */
public interface ReservationRepository {

  Reservation save(Reservation reservation);

  Optional<Reservation> findById(UUID id);

  /** The ACTIVE reservation of a customer, if any (BR3). */
  Optional<Reservation> findActiveByCustomer(String customerId);

  /** The EXPIRED reservations of a customer, the most recent first (BR9). */
  List<Reservation> findExpiredByCustomer(String customerId);

  /**
   * Replaces {@code expected} with {@code updated} only if the stored reservation is still {@code
   * expected}, atomically, so that two concurrent changes of one reservation cannot both succeed
   * (US-11: a cancel racing the expiry or a fault).
   */
  boolean replace(Reservation expected, Reservation updated);

  /** Removes a reservation whose boat could not be reserved after all (SLO4). */
  void delete(UUID id);

  /** Every ACTIVE reservation, to expire the ones whose hold is over (BR8). */
  List<Reservation> findActive();

  /** The ACTIVE reservations of a boat, to cancel them when it reports a fault (BR10). */
  List<Reservation> findActiveByBoat(UUID boatId);

  /** The most recently started reservation of a customer, in any state (US-11). */
  Optional<Reservation> findLatestByCustomer(String customerId);
}
