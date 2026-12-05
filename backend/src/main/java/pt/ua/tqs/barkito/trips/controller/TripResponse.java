package pt.ua.tqs.barkito.trips.controller;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import pt.ua.tqs.barkito.fleet.models.Berth;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.trips.application.TripDetails;
import pt.ua.tqs.barkito.trips.models.Trip;
import pt.ua.tqs.barkito.trips.models.TripStatus;

/**
 * A trip as the end user sees it, with the code painted on the boat, its state and its battery now
 * (null before its first telemetry reading). Once it ends, when, and its price in cents (US-13).
 * While it is in progress, the dock the boat reports being at (null on the canal) and the free
 * berths there, among which the end user chooses where to end it (BR14).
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
    Integer priceCents,
    UUID dockId,
    List<FreeBerth> freeBerths) {

  /** A berth the trip can end in. */
  public record FreeBerth(UUID id, int number) {

    static FreeBerth from(Berth berth) {
      return new FreeBerth(berth.id(), berth.number());
    }
  }

  /** An ended trip: no berth is offered. */
  static TripResponse from(TripDetails details) {
    return from(details, List.of());
  }

  static TripResponse from(TripDetails details, List<Berth> freeBerths) {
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
        trip.priceCents(),
        details.boat().status().map(BoatStatus::dockId).orElse(null),
        freeBerths.stream().map(FreeBerth::from).toList());
  }
}
