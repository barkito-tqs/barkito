package pt.ua.tqs.barkito.trips.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import pt.ua.tqs.barkito.trips.models.Reservation;
import pt.ua.tqs.barkito.trips.models.ReservationStatus;

public interface ReservationRepository extends JpaRepository<Reservation, UUID> {

  /** The reservation of a customer in a status; for ACTIVE there is at most one (BR3). */
  Optional<Reservation> findByCustomerIdAndStatus(String customerId, ReservationStatus status);

  /** The reservations of a customer in a status, the most recently ended first (BR9). */
  List<Reservation> findByCustomerIdAndStatusOrderByEndedAtDesc(
      String customerId, ReservationStatus status);

  /** The reservations in a status whose hold ends by {@code now}, to expire them (BR8). */
  List<Reservation> findByStatusAndExpiresAtLessThanEqual(ReservationStatus status, Instant now);

  /** The reservations of a boat in a status, to cancel them when it reports a fault (BR10). */
  List<Reservation> findByBoatIdAndStatus(UUID boatId, ReservationStatus status);

  /** The most recently started reservation of a customer, in any status (US-11). */
  Optional<Reservation> findFirstByCustomerIdOrderByStartedAtDesc(String customerId);
}
