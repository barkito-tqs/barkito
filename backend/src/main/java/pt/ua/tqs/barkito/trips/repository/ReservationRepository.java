package pt.ua.tqs.barkito.trips.repository;

import java.util.List;
import java.util.Optional;
import pt.ua.tqs.barkito.trips.models.Reservation;

/** Stores reservations; the in-memory implementation is replaced by Spring Data JPA in BRK-413. */
public interface ReservationRepository {

  Reservation save(Reservation reservation);

  /** The ACTIVE reservation of a customer, if any (BR3). */
  Optional<Reservation> findActiveByCustomer(String customerId);

  /** The EXPIRED reservations of a customer, the most recent first (BR9). */
  List<Reservation> findExpiredByCustomer(String customerId);
}
