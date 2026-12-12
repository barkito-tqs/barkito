package pt.ua.tqs.barkito.payments.repository;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pt.ua.tqs.barkito.payments.models.Payment;
import pt.ua.tqs.barkito.payments.models.PaymentKind;
import pt.ua.tqs.barkito.payments.models.PaymentStatus;

public interface PaymentRepository extends JpaRepository<Payment, UUID> {

  /** The movement of this kind of a trip; a trip has at most one deposit. */
  Optional<Payment> findByTripIdAndKind(UUID tripId, PaymentKind kind);

  /** The movement of this kind of a trip, locked until the transaction ends. */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select p from Payment p where p.tripId = :tripId and p.kind = :kind")
  Optional<Payment> findLockedByTripIdAndKind(
      @Param("tripId") UUID tripId, @Param("kind") PaymentKind kind);

  boolean existsByTripIdAndKindIn(UUID tripId, Collection<PaymentKind> kinds);

  /**
   * The movement of this kind in this status, locked until the transaction ends. BR16: a settlement
   * that failed after the commit leaves a PENDING capture, which the retry settles in place.
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query(
      "select p from Payment p where p.tripId = :tripId and p.kind = :kind and p.status = :status")
  Optional<Payment> findLockedByTripIdAndKindAndStatus(
      @Param("tripId") UUID tripId,
      @Param("kind") PaymentKind kind,
      @Param("status") PaymentStatus status);

  /** The movement of this kind of a reservation; a reservation has at most one hold fee. */
  Optional<Payment> findByReservationIdAndKind(UUID reservationId, PaymentKind kind);

  List<Payment> findByKindAndStatus(PaymentKind kind, PaymentStatus status);

  /** The movement, locked until the transaction ends. */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select p from Payment p where p.id = :id")
  Optional<Payment> findLockedById(@Param("id") UUID id);
}
