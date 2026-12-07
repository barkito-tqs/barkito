package pt.ua.tqs.barkito.trips.application;

/** BR5: the boat is not AVAILABLE or its battery is below 30 %. */
public class BoatNotBookableException extends RuntimeException {

  /** US-10: the boat the user chose to reserve, which they already know by its code. */
  public BoatNotBookableException(String boatCode) {
    super("%s is not available to reserve; pick another boat.".formatted(boatCode));
  }

  /**
   * US-12: the boat behind a typed unlock code. The message names neither the boat nor its state,
   * so a typed code does not tell which boat it belongs to.
   */
  public BoatNotBookableException() {
    super("This code cannot be used right now.");
  }
}
