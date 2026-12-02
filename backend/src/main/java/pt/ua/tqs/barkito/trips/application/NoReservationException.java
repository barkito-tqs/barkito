package pt.ua.tqs.barkito.trips.application;

/** The customer has never reserved a boat. */
public class NoReservationException extends RuntimeException {

  public NoReservationException() {
    super("You have no reservations yet.");
  }
}
