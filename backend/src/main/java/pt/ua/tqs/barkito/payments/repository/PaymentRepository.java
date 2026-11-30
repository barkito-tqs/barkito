package pt.ua.tqs.barkito.payments.repository;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pt.ua.tqs.barkito.payments.models.Payment;
import pt.ua.tqs.barkito.payments.models.PaymentKind;

public interface PaymentRepository extends JpaRepository<Payment, UUID> {

  /** The movement of this kind of a trip; a trip has at most one deposit. */
  Optional<Payment> findByTripIdAndKind(UUID tripId, PaymentKind kind);

  /** The movement of this kind of a trip, locked until the transaction ends. */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select p from Payment p where p.tripId = :tripId and p.kind = :kind")
  Optional<Payment> findLockedByTripIdAndKind(
      @Param("tripId") UUID tripId, @Param("kind") PaymentKind kind);

  boolean existsByTripIdAndKindIn(UUID tripId, Collection<PaymentKind> kinds);
}
