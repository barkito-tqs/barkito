package pt.ua.tqs.barkito.trips.port;

/** Pushes notices about their trip to an end user who is signed in to the web UI (BRK-65). */
public interface TripNotifier {

  /** Tells the end user {@code customerId} that their trip is near or at its maximum (BR12). */
  void overtimeWarning(String customerId, OvertimeWarningNotice notice);

  /**
   * Tells the end user {@code customerId} that their boat's battery is low and where to go (BR7).
   */
  void lowBatteryWarning(String customerId, LowBatteryNotice notice);

  /** Tells the end user {@code customerId} that their trip ended on the canal (BR16). */
  void tripEnded(String customerId, TripEndedNotice notice);

  /**
   * Tells the end user {@code customerId} that their boat has been stationary for 5 minutes (BR15).
   */
  void abandonWarning(String customerId, AbandonWarningNotice notice);
}
