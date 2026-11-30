package pt.ua.tqs.barkito.trips.repository;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pt.ua.tqs.barkito.trips.models.Trip;
import pt.ua.tqs.barkito.trips.models.TripStatus;

public interface TripRepository extends JpaRepository<Trip, UUID> {

  /** The trip of a customer in a status; for IN_PROGRESS there is at most one. */
  Optional<Trip> findByCustomerIdAndStatus(String customerId, TripStatus status);

  /**
   * The same, locked until the transaction ends, so that two requests ending one trip queue; the
   * second then finds the trip no longer in that status.
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select trip from Trip trip where trip.customerId = :customerId and trip.status = :status")
  Optional<Trip> findLockedByCustomerIdAndStatus(
      @Param("customerId") String customerId, @Param("status") TripStatus status);
}
