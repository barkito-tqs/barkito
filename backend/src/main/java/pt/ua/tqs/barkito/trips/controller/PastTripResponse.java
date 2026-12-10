package pt.ua.tqs.barkito.trips.controller;

import java.time.Instant;
import java.util.UUID;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.trips.application.PastTrip;
import pt.ua.tqs.barkito.trips.models.Trip;

/**
 * US-29: an ended trip on the end user's dashboard: its boat, the names of the docks it went from
 * and to, when, and its price as it was charged, shown apart (BR8, BR11, BR12). {@code startDock}
 * is null when the trip started before the start dock was kept; {@code endDock} is null when the
 * trip did not end in a berth.
 */
public record PastTripResponse(
    UUID id,
    String boatCode,
    BoatType boatType,
    String startDock,
    String endDock,
    Instant startedAt,
    Instant endedAt,
    TripPriceResponse price) {

  static PastTripResponse from(PastTrip past) {
    Trip trip = past.trip();
    return new PastTripResponse(
        trip.id(),
        past.boatCode(),
        trip.boatType(),
        past.startDock(),
        past.endDock(),
        trip.startedAt(),
        trip.endedAt(),
        trip.price().map(TripPriceResponse::from).orElse(null));
  }
}
