package pt.ua.tqs.barkito.trips.application;

/** The customer has no trip IN_PROGRESS. */
public class NoTripInProgressException extends RuntimeException {

  public NoTripInProgressException() {
    super("You have no trip in progress.");
  }
}
