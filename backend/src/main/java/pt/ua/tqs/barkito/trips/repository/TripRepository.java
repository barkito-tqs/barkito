package pt.ua.tqs.barkito.trips.repository;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import pt.ua.tqs.barkito.trips.models.Trip;
import pt.ua.tqs.barkito.trips.models.TripStatus;

public interface TripRepository extends JpaRepository<Trip, UUID> {

  /** The trip of a customer in a status; for IN_PROGRESS there is at most one. */
  Optional<Trip> findByCustomerIdAndStatus(String customerId, TripStatus status);
}
