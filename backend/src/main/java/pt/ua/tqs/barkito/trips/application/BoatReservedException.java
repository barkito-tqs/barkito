package pt.ua.tqs.barkito.trips.application;

/**
 * US-12: another user reserved the boat, which stays RESERVED for them. The message does not name
 * the boat, so a typed code does not tell which boat it belongs to.
 */
public class BoatReservedException extends RuntimeException {

  public BoatReservedException() {
    super("This boat is reserved by someone else.");
  }
}
