package pt.ua.tqs.barkito.trips.application;

/** BR3: the account already holds an active boat. */
public class ActiveBoatExistsException extends RuntimeException {

  public ActiveBoatExistsException() {
    super("You already have a reserved boat; an account holds only one boat at a time.");
  }
}
