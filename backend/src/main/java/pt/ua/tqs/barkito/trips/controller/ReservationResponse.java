package pt.ua.tqs.barkito.trips.controller;

import java.time.Instant;
import java.util.UUID;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.trips.models.Reservation;
import pt.ua.tqs.barkito.trips.models.ReservationStatus;

/** A reservation as the end user sees it, with the code painted on the boat. */
public record ReservationResponse(
    UUID id,
    UUID boatId,
    String boatCode,
    BoatType boatType,
    ReservationStatus status,
    Instant startedAt,
    Instant expiresAt) {

  public static ReservationResponse from(Reservation reservation, String boatCode) {
    return new ReservationResponse(
        reservation.id(),
        reservation.boatId(),
        boatCode,
        reservation.boatType(),
        reservation.status(),
        reservation.startedAt(),
        reservation.expiresAt());
  }
}
