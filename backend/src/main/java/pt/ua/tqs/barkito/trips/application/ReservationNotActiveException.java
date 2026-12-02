package pt.ua.tqs.barkito.trips.application;

/** The reservation was already cancelled, expired or unlocked (US-11). */
public class ReservationNotActiveException extends RuntimeException {

  public ReservationNotActiveException() {
    super("This reservation has already ended.");
  }
}
