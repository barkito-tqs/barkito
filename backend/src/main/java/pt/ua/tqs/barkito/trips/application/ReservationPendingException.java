package pt.ua.tqs.barkito.trips.application;

/** The boat of this reservation is still being reserved, so it cannot be cancelled yet. */
public class ReservationPendingException extends RuntimeException {

  public ReservationPendingException() {
    super("This reservation is still being made; try again in a moment.");
  }
}
