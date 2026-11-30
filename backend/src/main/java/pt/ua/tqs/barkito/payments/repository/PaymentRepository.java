package pt.ua.tqs.barkito.payments.repository;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import pt.ua.tqs.barkito.payments.models.Payment;
import pt.ua.tqs.barkito.payments.models.PaymentKind;

public interface PaymentRepository extends JpaRepository<Payment, UUID> {

  /** The movement of this kind of a trip; a trip has at most one deposit. */
  Optional<Payment> findByTripIdAndKind(UUID tripId, PaymentKind kind);

  boolean existsByTripIdAndKindIn(UUID tripId, Collection<PaymentKind> kinds);
}
