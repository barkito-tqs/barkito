package pt.ua.tqs.barkito.trips.models;

import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;

/**
 * Why a trip ended without the end user ending it at a berth, so the end user is told what
 * happened. BR16: {@link #BATTERY_EMPTY} or {@link #BOAT_FAULT} on the canal. BR15: {@link
 * #ABANDONED} once the boat has been stationary for 10 minutes.
 */
public enum TripEndReason {
  BATTERY_EMPTY,
  BOAT_FAULT,
  ABANDONED;

  /** BR16: BATTERY_EMPTY at {@link Boat#EMPTY_BATTERY_PERCENT}, otherwise BOAT_FAULT. */
  public static TripEndReason of(BoatStatus status) {
    return status.batteryPercent() == Boat.EMPTY_BATTERY_PERCENT ? BATTERY_EMPTY : BOAT_FAULT;
  }
}
