package pt.ua.tqs.barkito.payments.models;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * One money movement of a trip at the payment gateway (US-17): its deposit, what was captured or
 * released of it, and the charge for what it did not cover. Rows are never changed: each movement
 * is a new row.
 */
@Entity
@Table(name = "payment")
public class Payment {

  @Id private UUID id;

  @Column(name = "customer_id", nullable = false)
  private UUID customerId;

  @Column(name = "trip_id", nullable = false)
  private UUID tripId;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private PaymentKind kind;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private PaymentStatus status;

  @Column(name = "amount_cents", nullable = false)
  private int amountCents;

  @Column(name = "gateway_reference")
  private String gatewayReference;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  protected Payment() {}

  private Payment(
      UUID customerId,
      UUID tripId,
      PaymentKind kind,
      PaymentStatus status,
      int amountCents,
      String gatewayReference,
      Instant createdAt) {
    this.id = UUID.randomUUID();
    this.customerId = Objects.requireNonNull(customerId);
    this.tripId = Objects.requireNonNull(tripId);
    this.kind = Objects.requireNonNull(kind);
    this.status = Objects.requireNonNull(status);
    this.amountCents = amountCents;
    this.gatewayReference = gatewayReference;
    this.createdAt = Objects.requireNonNull(createdAt);
  }

  /** A new money movement of a trip. The reference is null when the gateway gave none. */
  public static Payment record(
      UUID customerId,
      UUID tripId,
      PaymentKind kind,
      PaymentStatus status,
      int amountCents,
      String gatewayReference,
      Instant createdAt) {
    return new Payment(customerId, tripId, kind, status, amountCents, gatewayReference, createdAt);
  }

  public UUID id() {
    return id;
  }

  public UUID customerId() {
    return customerId;
  }

  public UUID tripId() {
    return tripId;
  }

  public PaymentKind kind() {
    return kind;
  }

  public PaymentStatus status() {
    return status;
  }

  public int amountCents() {
    return amountCents;
  }

  public String gatewayReference() {
    return gatewayReference;
  }

  public Instant createdAt() {
    return createdAt;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof Payment payment && id.equals(payment.id);
  }

  @Override
  public int hashCode() {
    return id.hashCode();
  }
}
