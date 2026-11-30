package pt.ua.tqs.barkito.trips.models;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import pt.ua.tqs.barkito.fleet.models.BoatType;

/**
 * A boat held for an end user before they unlock it (US-10). The customer is the subject of their
 * token. The end is null while the reservation is ACTIVE.
 */
@Entity
@Table(name = "reservation")
public class Reservation {

  /** Business rule BR8: a reservation holds the boat for up to 15 minutes. */
  public static final Duration HOLD = Duration.ofMinutes(15);

  @Id private UUID id;

  @Column(name = "customer_id", nullable = false)
  private String customerId;

  @Column(name = "boat_id", nullable = false)
  private UUID boatId;

  @Enumerated(EnumType.STRING)
  @Column(name = "boat_type", nullable = false)
  private BoatType boatType;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private ReservationStatus status;

  @Column(name = "created_at", nullable = false)
  private Instant startedAt;

  @Column(name = "expires_at", nullable = false)
  private Instant expiresAt;

  @Column(name = "ended_at")
  private Instant endedAt;

  protected Reservation() {}

  public Reservation(
      UUID id,
      String customerId,
      UUID boatId,
      BoatType boatType,
      ReservationStatus status,
      Instant startedAt,
      Instant endedAt) {
    this.id = Objects.requireNonNull(id);
    this.customerId = Objects.requireNonNull(customerId);
    this.boatId = Objects.requireNonNull(boatId);
    this.boatType = Objects.requireNonNull(boatType);
    this.status = Objects.requireNonNull(status);
    this.startedAt = Objects.requireNonNull(startedAt);
    this.expiresAt = startedAt.plus(HOLD);
    this.endedAt = endedAt;
  }

  /** Lifecycle transition 5: a new reservation holds the boat from now (BR8). */
  public static Reservation start(String customerId, UUID boatId, BoatType boatType, Instant now) {
    return new Reservation(
        UUID.randomUUID(), customerId, boatId, boatType, ReservationStatus.ACTIVE, now, null);
  }

  public UUID id() {
    return id;
  }

  public String customerId() {
    return customerId;
  }

  public UUID boatId() {
    return boatId;
  }

  public BoatType boatType() {
    return boatType;
  }

  public ReservationStatus status() {
    return status;
  }

  public Instant startedAt() {
    return startedAt;
  }

  /** When the hold ends (BR8). */
  public Instant expiresAt() {
    return expiresAt;
  }

  public Instant endedAt() {
    return endedAt;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof Reservation reservation && id.equals(reservation.id);
  }

  @Override
  public int hashCode() {
    return id.hashCode();
  }
}
