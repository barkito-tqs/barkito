package pt.ua.tqs.barkito.trips.models;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import pt.ua.tqs.barkito.fleet.models.BoatType;

/**
 * A boat held for an end user before they unlock it (US-10). The customer is the subject of their
 * token. The end is null while the reservation is ACTIVE.
 */
public record Reservation(
    UUID id,
    String customerId,
    UUID boatId,
    BoatType boatType,
    ReservationStatus status,
    Instant startedAt,
    Instant endedAt) {

  /** Business rule BR8: a reservation holds the boat for up to 15 minutes. */
  public static final Duration HOLD = Duration.ofMinutes(15);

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
        UUID.randomUUID(), customerId, boatId, boatType, ReservationStatus.ACTIVE, now, null);
  }

  /** When the hold ends (BR8). */
  public Instant expiresAt() {
    return startedAt.plus(HOLD);
  }
}
