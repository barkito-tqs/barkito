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
import java.util.Optional;
import java.util.UUID;
import pt.ua.tqs.barkito.fleet.models.BoatType;

/**
 * The use of a boat from unlock to its end. The customer is the subject of their token. The end,
 * the berth it ended in and the price in cents are null while the trip is IN_PROGRESS (US-13). A
 * trip unlocked from a reservation keeps it, so its hold fee is added to the price (US-18, BR8).
 * {@code version} makes a stale copy refuse to overwrite a newer one, so a trip ends once.
 */
@Entity
@Table(name = "trip")
public class Trip {

  @Id private UUID id;

  @Column(name = "customer_id", nullable = false)
  private String customerId;

  @Column(name = "boat_id", nullable = false)
  private UUID boatId;

  @Column(name = "reservation_id")
  private UUID reservationId;

  @Enumerated(EnumType.STRING)
  @Column(name = "boat_type", nullable = false)
  private BoatType boatType;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private TripStatus status;

  @Column(name = "started_at", nullable = false)
  private Instant startedAt;

  @Column(name = "ended_at")
  private Instant endedAt;

  @Column(name = "end_berth_id")
  private UUID endBerthId;

  @Column(name = "price_cents")
  private Integer priceCents;

  @Version private Long version;

  protected Trip() {}

  private Trip(
      String customerId, UUID boatId, UUID reservationId, BoatType boatType, Instant startedAt) {
    this.id = UUID.randomUUID();
    this.customerId = Objects.requireNonNull(customerId);
    this.boatId = Objects.requireNonNull(boatId);
    this.reservationId = reservationId;
    this.boatType = Objects.requireNonNull(boatType);
    this.status = TripStatus.IN_PROGRESS;
    this.startedAt = Objects.requireNonNull(startedAt);
  }

  /** A trip that starts now, when the boat is unlocked (US-12). */
  public static Trip start(String customerId, UUID boatId, BoatType boatType, Instant now) {
    return new Trip(customerId, boatId, null, boatType, now);
  }

  /** A trip that starts now on the boat of {@code converted}, unlocked by its customer (US-18). */
  public static Trip start(Reservation converted, Instant now) {
    if (converted.status() != ReservationStatus.CONVERTED) {
      throw new IllegalStateException(
          "Reservation %s is %s, not CONVERTED".formatted(converted.id(), converted.status()));
    }
    return new Trip(
        converted.customerId(), converted.boatId(), converted.id(), converted.boatType(), now);
  }

  /**
   * US-13: the trip ends in a berth now, and is charged its price (BR11) plus the hold fee of its
   * reservation (BR8), {@link TripPrice#NO_HOLD_FEE} without one.
   */
  public void end(UUID berthId, Instant now, int holdFeeCents) {
    if (status != TripStatus.IN_PROGRESS) {
      throw new IllegalStateException("Trip " + id + " has already ended");
    }
    this.status = TripStatus.ENDED;
    this.endedAt = Objects.requireNonNull(now);
    this.endBerthId = Objects.requireNonNull(berthId);
    this.priceCents =
        TripPrice.of(boatType, Duration.between(startedAt, now), holdFeeCents).totalCents();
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

  /** The reservation the trip started from, empty for a trip unlocked without one. */
  public Optional<UUID> reservationId() {
    return Optional.ofNullable(reservationId);
  }

  public BoatType boatType() {
    return boatType;
  }

  public TripStatus status() {
    return status;
  }

  public Instant startedAt() {
    return startedAt;
  }

  public Instant endedAt() {
    return endedAt;
  }

  public UUID endBerthId() {
    return endBerthId;
  }

  public Integer priceCents() {
    return priceCents;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof Trip trip && id.equals(trip.id);
  }

  @Override
  public int hashCode() {
    return id.hashCode();
  }
}
