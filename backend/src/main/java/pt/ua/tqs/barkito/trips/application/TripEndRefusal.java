package pt.ua.tqs.barkito.trips.application;

/** BR14: why telemetry does not let a trip end where the boat is. */
public enum TripEndRefusal {
  /** The boat reports no berth, or no telemetry yet. */
  NOT_MOORED,
  /** The boat is moored in a berth the client has taken out of service. */
  BERTH_NOT_IN_SERVICE,
  /** Another boat, not on a trip, is moored in the berth. */
  BERTH_TAKEN
}
