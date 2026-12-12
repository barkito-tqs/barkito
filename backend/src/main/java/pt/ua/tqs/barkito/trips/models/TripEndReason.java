package pt.ua.tqs.barkito.trips.models;

import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;

/** BR16: why a trip ended on the canal, so the end user is told what happened. */
public enum TripEndReason {
  BATTERY_EMPTY,
  BOAT_FAULT;

  /** BR16: BATTERY_EMPTY at {@link Boat#EMPTY_BATTERY_PERCENT}, otherwise BOAT_FAULT. */
  public static TripEndReason of(BoatStatus status) {
    return status.batteryPercent() == Boat.EMPTY_BATTERY_PERCENT ? BATTERY_EMPTY : BOAT_FAULT;
  }
}
