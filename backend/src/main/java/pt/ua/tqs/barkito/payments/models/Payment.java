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
 * One money movement at the payment gateway: of a trip (US-17), its deposit, what was captured or
 * released of it, and the charge for what it did not cover; or of a reservation (US-19), its hold
 * fee. A movement belongs to exactly one trip or one reservation. Rows are never changed, each
 * movement is a new row, except a PENDING one, which is settled once when it is charged.
 */
@Entity
@Table(name = "payment")
public class Payment {

  @Id private UUID id;

  @Column(name = "customer_id", nullable = false)
  private UUID customerId;

  @Column(name = "trip_id")
  private UUID tripId;

  @Column(name = "reservation_id")
  private UUID reservationId;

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
      UUID reservationId,
      PaymentKind kind,
      PaymentStatus status,
      int amountCents,
      String gatewayReference,
      Instant createdAt) {
    this.id = UUID.randomUUID();
    this.customerId = Objects.requireNonNull(customerId);
    if ((tripId == null) == (reservationId == null)) {
      throw new IllegalArgumentException("A payment belongs to exactly one trip or reservation");
    }
    this.tripId = tripId;
    this.reservationId = reservationId;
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
    return new Payment(
        customerId,
        Objects.requireNonNull(tripId),
        null,
        kind,
        status,
        amountCents,
        gatewayReference,
        createdAt);
  }

  /** The hold fee of a reservation (BR8), waiting to be charged to the saved card (US-19). */
  public static Payment pendingHoldFee(
      UUID customerId, UUID reservationId, int amountCents, Instant createdAt) {
    return new Payment(
        customerId,
        null,
        Objects.requireNonNull(reservationId),
        PaymentKind.HOLD_FEE,
        PaymentStatus.PENDING,
        amountCents,
        null,
        createdAt);
  }

  /**
   * Settles a PENDING movement once it was charged ({@code CAPTURED}, with the gateway's reference)
   * or could not be ({@code FAILED}, with none).
   *
   * @throws IllegalStateException when the movement is not PENDING
   */
  public void settle(PaymentStatus newStatus, String reference) {
    if (status != PaymentStatus.PENDING) {
      throw new IllegalStateException("Payment %s is already %s.".formatted(id, status));
    }
    this.status = Objects.requireNonNull(newStatus);
    this.gatewayReference = reference;
  }

  public UUID id() {
    return id;
  }

  public UUID customerId() {
    return customerId;
  }

  /** The trip of the movement; null for the hold fee of a reservation. */
  public UUID tripId() {
    return tripId;
  }

  /** The reservation of a hold fee; null for a movement of a trip. */
  public UUID reservationId() {
    return reservationId;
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
