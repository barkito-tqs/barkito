package pt.ua.tqs.barkito.trips.controller;

import java.time.Instant;
import java.util.UUID;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.trips.models.Reservation;
import pt.ua.tqs.barkito.trips.models.ReservationEndReason;
import pt.ua.tqs.barkito.trips.models.ReservationStatus;

/**
 * A reservation as the end user sees it, with the code painted on the boat and the dock where it is
 * moored (null when telemetry has not placed it in a berth). Once it ends, its end, why it ended
 * and the hold fee in cents (US-11).
 */
public record ReservationResponse(
    UUID id,
    UUID boatId,
    String boatCode,
    BoatType boatType,
    UUID dockId,
    ReservationStatus status,
    Instant startedAt,
    Instant expiresAt,
    Instant endedAt,
    ReservationEndReason endReason,
    Integer holdFeeCents) {

  public static ReservationResponse from(Reservation reservation, String boatCode, UUID dockId) {
    return new ReservationResponse(
        reservation.id(),
        reservation.boatId(),
        boatCode,
        reservation.boatType(),
        dockId,
        reservation.status(),
        reservation.startedAt(),
        reservation.expiresAt(),
        reservation.endedAt(),
        reservation.endReason(),
        reservation.holdFeeCents());
  }
}
