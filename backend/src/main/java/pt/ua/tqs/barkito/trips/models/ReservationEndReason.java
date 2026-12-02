package pt.ua.tqs.barkito.trips.models;

/**
 * Why a reservation ended without becoming a trip (US-11): the user cancelled it (BR8), it was not
 * unlocked within the hold (BR8, BR9), or the boat reported a fault (BR10).
 */
public enum ReservationEndReason {
  CANCELLED_BY_USER,
  EXPIRED,
  BOAT_FAULT
}
