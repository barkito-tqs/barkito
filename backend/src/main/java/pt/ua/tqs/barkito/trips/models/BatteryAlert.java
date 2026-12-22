package pt.ua.tqs.barkito.trips.models;

/** BR7: who is told that the battery of a boat on a trip is running low. */
public enum BatteryAlert {
  /** The end user on the trip, at {@link Trip#LOW_BATTERY_PERCENT} or less. */
  USER,
  /**
   * The operators, at {@link Trip#CRITICAL_BATTERY_PERCENT} or less, or sooner when no dock has a
   * free berth.
   */
  OPERATOR
}
