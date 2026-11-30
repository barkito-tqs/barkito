package pt.ua.tqs.barkito.trips.models;

/**
 * The states of a reservation (US-10, US-11): ACTIVE while the boat is held, then CONVERTED when it
 * becomes a trip (US-18), CANCELLED by the user or EXPIRED after the hold (BR8, BR9).
 */
public enum ReservationStatus {
  ACTIVE,
  CONVERTED,
  CANCELLED,
  EXPIRED
}
