package pt.ua.tqs.barkito.trips.application;

/** BR5: the boat is not AVAILABLE or its battery is below 30 %. */
public class BoatNotBookableException extends RuntimeException {

  public BoatNotBookableException(String boatCode) {
    this(boatCode, "reserve");
  }

  /** The boat is not available for {@code action}, such as "reserve" or "unlock" (US-12). */
  public BoatNotBookableException(String boatCode, String action) {
    super("%s is not available to %s; pick another boat.".formatted(boatCode, action));
  }
}
