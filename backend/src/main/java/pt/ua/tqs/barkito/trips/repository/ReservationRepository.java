package pt.ua.tqs.barkito.trips.repository;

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
}
