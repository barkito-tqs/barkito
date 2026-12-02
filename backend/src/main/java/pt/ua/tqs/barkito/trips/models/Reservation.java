package pt.ua.tqs.barkito.trips.models;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import pt.ua.tqs.barkito.fleet.models.BoatType;

/**
 * A boat held for an end user before they unlock it (US-10). The customer is the subject of their
 * token. The end, its reason and the hold fee in cents are null while the reservation is ACTIVE;
 * they are set when it is cancelled, expires or the boat reports a fault (US-11). A reservation
 * converted into a trip (US-18) has an end and a hold fee but no end reason. {@code version} makes
 * a stale copy refuse to overwrite a newer one, so a cancel, the expiry and a fault cannot all end
 * the same reservation.
 */
@Entity
@Table(name = "reservation")
public class Reservation {

  /** Business rule BR8: a reservation holds the boat for up to 15 minutes. */
  public static final Duration HOLD = Duration.ofMinutes(HoldFee.MAX_MINUTES);

  /** Business rule BR10: a reservation cancelled because its boat reported a fault is free. */
  public static final int NO_FEE = 0;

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

  @Enumerated(EnumType.STRING)
  @Column(name = "end_reason")
  private ReservationEndReason endReason;

  @Column(name = "hold_fee_cents")
  private Integer holdFeeCents;

  @Version private Long version;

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

  public ReservationEndReason endReason() {
    return endReason;
  }

  public Integer holdFeeCents() {
    return holdFeeCents;
  }

  /** Whether the hold is over at {@code now} while the reservation is still active (BR8). */
  public boolean isDue(Instant now) {
    return status == ReservationStatus.ACTIVE && !now.isBefore(expiresAt);
  }

  /**
   * BR8: the user cancels and pays the started minutes of hold. From the expiry on, the reservation
   * expires instead (14:59 cancels, 15:00 expires).
   */
  public void cancel(Instant now) {
    requireActive();
    if (isDue(now)) {
      expire();
      return;
    }
    int fee = HoldFee.cents(boatType, Duration.between(startedAt, now));
    end(ReservationStatus.CANCELLED, now, ReservationEndReason.CANCELLED_BY_USER, fee);
  }

  /** BR8: not unlocked within the hold, it expires at its expiry and pays the maximum. */
  public void expire() {
    requireActive();
    end(
        ReservationStatus.EXPIRED,
        expiresAt,
        ReservationEndReason.EXPIRED,
        HoldFee.maxCents(boatType));
  }

  /**
   * BR8: the user unlocks the reserved boat, so the reservation becomes a trip and its started
   * minutes of hold are added to the trip's price. From the expiry on, the reservation expires
   * instead and the unlock is refused (14:59 converts, 15:00 expires).
   *
   * @throws ReservationExpiredException when the hold is over, after expiring the reservation
   */
  public void convert(Instant now) {
    requireActive();
    if (isDue(now)) {
      expire();
      throw new ReservationExpiredException(id);
    }
    int fee = HoldFee.cents(boatType, Duration.between(startedAt, now));
    end(ReservationStatus.CONVERTED, now, null, fee);
  }

  /** BR10: the reserved boat reported a fault, so the reservation is cancelled with no fee. */
  public void cancelForFault(Instant now) {
    requireActive();
    end(ReservationStatus.CANCELLED, now, ReservationEndReason.BOAT_FAULT, NO_FEE);
  }

  private void end(
      ReservationStatus newStatus, Instant end, ReservationEndReason reason, int feeCents) {
    this.status = newStatus;
    this.endedAt = end;
    this.endReason = reason;
    this.holdFeeCents = feeCents;
  }

  private void requireActive() {
    if (status != ReservationStatus.ACTIVE) {
      throw new IllegalStateException("Reservation %s is already %s.".formatted(id, status));
    }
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
