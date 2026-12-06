package pt.ua.tqs.barkito.trips.controller;

import java.time.Instant;
import java.util.UUID;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.trips.application.TripDetails;
import pt.ua.tqs.barkito.trips.models.Trip;
import pt.ua.tqs.barkito.trips.models.TripStatus;

/**
 * A trip as the end user sees it, with the code painted on the boat, its state and its battery now
 * (null before its first telemetry reading), and the maximum duration before overtime (BR12). Once
 * it ends, when, and the breakdown of its price (US-13, BRK-65); null while there is none.
 */
public record TripResponse(
    UUID id,
    UUID boatId,
    String boatCode,
    BoatType boatType,
    BoatState boatState,
    Integer batteryPercent,
    TripStatus status,
    Instant startedAt,
    Instant endedAt,
    int maxMinutes,
    TripPriceResponse price) {

  static TripResponse from(TripDetails details) {
    Trip trip = details.trip();
    return new TripResponse(
        trip.id(),
        trip.boatId(),
        details.boat().code(),
        trip.boatType(),
        details.boat().state(),
        details.boat().status().map(BoatStatus::batteryPercent).orElse(null),
        trip.status(),
        trip.startedAt(),
        trip.endedAt(),
        trip.maxMinutes(),
        trip.price().map(TripPriceResponse::from).orElse(null));
  }
}
