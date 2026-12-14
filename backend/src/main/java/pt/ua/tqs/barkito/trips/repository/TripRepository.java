package pt.ua.tqs.barkito.trips.repository;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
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
   * US-29: the customer's trips in a status that keep the breakdown of their price, the last one to
   * end first. The trips ended before the breakdown was kept (BRK-65) are left out.
   */
  List<Trip> findByCustomerIdAndStatusAndUnlockCentsNotNullOrderByEndedAtDesc(
      String customerId, TripStatus status);

  /**
   * The same, locked until the transaction ends, so that two requests ending one trip queue; the
   * second then finds the trip no longer in that status.
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select trip from Trip trip where trip.customerId = :customerId and trip.status = :status")
  Optional<Trip> findLockedByCustomerIdAndStatus(
      @Param("customerId") String customerId, @Param("status") TripStatus status);

  /** US-31: the trips under way at some moment from {@code start} until before {@code end}. */
  @Query(
      """
      select trip from Trip trip
      where trip.startedAt < :end and (trip.endedAt is null or trip.endedAt >= :start)
      """)
  List<Trip> findUnderWayBetween(@Param("start") Instant start, @Param("end") Instant end);

  /**
   * The ids of the trips in progress whose end user is owed a warning at {@code now}: the trip is
   * {@code minutesBeforeMax} or less from its maximum and the limit warning has not been sent yet.
   * The trips that are not near their maximum are left out, so they are not locked to be checked.
   */
  @Query(
      value =
          "select id from trip where status = 'IN_PROGRESS' and warned_limit_at is null"
              + " and started_at + make_interval(mins => max_minutes - :minutesBeforeMax) <= :now",
      nativeQuery = true)
  List<UUID> findIdsDueAWarning(
      @Param("now") Instant now, @Param("minutesBeforeMax") int minutesBeforeMax);

  /**
   * BR7: the trip of a boat in a status, locked until the transaction ends, so that two readings of
   * the boat checked at once queue and the second sees what the first marked.
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select trip from Trip trip where trip.boatId = :boatId and trip.status = :status")
  Optional<Trip> findLockedByBoatIdAndStatus(
      @Param("boatId") UUID boatId, @Param("status") TripStatus status);

  /**
   * A trip locked until the transaction ends, so that warning it and ending it queue; the second
   * then finds it as the first left it.
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select trip from Trip trip where trip.id = :id")
  Optional<Trip> findLockedById(@Param("id") UUID id);

  /**
   * BR15: the ids of the trips in progress whose boat has been stationary since {@code cutoff} at
   * the latest. The trips with no stop time or a later one are left out, so they are not locked to
   * be checked.
   */
  @Query(
      value = "select id from trip where status = 'IN_PROGRESS' and stationary_since <= :cutoff",
      nativeQuery = true)
  List<UUID> findIdsStationarySince(@Param("cutoff") Instant cutoff);
}
