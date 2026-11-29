package pt.ua.tqs.barkito.trips.application;

/** The customer has no ACTIVE reservation. */
public class NoActiveReservationException extends RuntimeException {

  public NoActiveReservationException() {
    super("You have no active reservation.");
  }
}
