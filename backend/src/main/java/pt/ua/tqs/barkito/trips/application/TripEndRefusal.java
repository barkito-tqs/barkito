package pt.ua.tqs.barkito.trips.application;

/** BR14: why a trip cannot end in the berth the end user chose. */
public enum TripEndRefusal {
  /** The boat reports no dock (it is on the canal), or no telemetry yet. */
  NOT_MOORED,
  /** The berth is not one of the dock the boat is at, or does not exist. */
  WRONG_DOCK,
  /** The berth is out of service. */
  BERTH_NOT_IN_SERVICE,
  /** As many boats as the client lets moor at the dock are already there. */
  DOCK_FULL,
  /** Another boat is moored in the berth. */
  BERTH_TAKEN
}
