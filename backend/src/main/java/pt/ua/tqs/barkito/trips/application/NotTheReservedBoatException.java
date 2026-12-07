package pt.ua.tqs.barkito.trips.application;

/**
 * US-12: the user holds a reservation of another boat than the one whose code they gave. The
 * message does not tell which boat the code belongs to, nor its state.
 */
public class NotTheReservedBoatException extends RuntimeException {

  public NotTheReservedBoatException() {
    super("This code is not valid. Scan or type the code of the boat you reserved.");
  }
}
