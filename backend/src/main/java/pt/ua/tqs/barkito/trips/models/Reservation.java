package pt.ua.tqs.barkito.trips.models;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import pt.ua.tqs.barkito.fleet.models.BoatType;

/**
 * A boat held for an end user before they unlock it (US-10). The customer is the subject of their
 * token. The end, its reason and the hold fee in cents are null while the reservation is ACTIVE;
 * they are set when it is cancelled, expires or the boat reports a fault (US-11).
 */
public record Reservation(
    UUID id,
    String customerId,
    UUID boatId,
    BoatType boatType,
    ReservationStatus status,
    Instant startedAt,
    Instant endedAt,
    ReservationEndReason endReason,
    Integer holdFeeCents) {

  /** Business rule BR8: a reservation holds the boat for up to 15 minutes. */
  public static final Duration HOLD = Duration.ofMinutes(HoldFee.MAX_MINUTES);

  /** Business rule BR10: a reservation cancelled because its boat reported a fault is free. */
  public static final int NO_FEE = 0;

  public Reservation {
    Objects.requireNonNull(id);
    Objects.requireNonNull(customerId);
    Objects.requireNonNull(boatId);
    Objects.requireNonNull(boatType);
    Objects.requireNonNull(status);
    Objects.requireNonNull(startedAt);
  }

  /** Lifecycle transition 5: a new reservation holds the boat from now (BR8). */
  public static Reservation start(String customerId, UUID boatId, BoatType boatType, Instant now) {
    return new Reservation(
        UUID.randomUUID(),
        customerId,
        boatId,
        boatType,
        ReservationStatus.ACTIVE,
        now,
        null,
        null,
        null);
  }

  /** When the hold ends (BR8). */
  public Instant expiresAt() {
    return startedAt.plus(HOLD);
  }

  /** Whether the hold is over at {@code now} while the reservation is still active (BR8). */
  public boolean isDue(Instant now) {
    return status == ReservationStatus.ACTIVE && !now.isBefore(expiresAt());
  }

  /**
   * BR8: the user cancels and pays the started minutes of hold. From the expiry on, the reservation
   * expires instead (14:59 cancels, 15:00 expires).
   */
  public Reservation cancel(Instant now) {
    requireActive();
    if (isDue(now)) {
      return expire();
    }
    int fee = HoldFee.cents(boatType, Duration.between(startedAt, now));
    return end(ReservationStatus.CANCELLED, now, ReservationEndReason.CANCELLED_BY_USER, fee);
  }

  /** BR8: not unlocked within the hold, it expires at its expiry and pays the maximum. */
  public Reservation expire() {
    requireActive();
    return end(
        ReservationStatus.EXPIRED,
        expiresAt(),
        ReservationEndReason.EXPIRED,
        HoldFee.maxCents(boatType));
  }

  /** BR10: the reserved boat reported a fault, so the reservation is cancelled with no fee. */
  public Reservation cancelForFault(Instant now) {
    requireActive();
    return end(ReservationStatus.CANCELLED, now, ReservationEndReason.BOAT_FAULT, NO_FEE);
  }

  private Reservation end(
      ReservationStatus newStatus, Instant end, ReservationEndReason reason, int feeCents) {
    return new Reservation(
        id, customerId, boatId, boatType, newStatus, startedAt, end, reason, feeCents);
  }

  private void requireActive() {
    if (status != ReservationStatus.ACTIVE) {
      throw new IllegalStateException("Reservation %s is already %s.".formatted(id, status));
    }
  }
}
