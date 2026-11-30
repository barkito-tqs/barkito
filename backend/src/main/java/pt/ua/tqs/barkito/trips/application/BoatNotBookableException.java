package pt.ua.tqs.barkito.trips.application;

/** BR5: the boat is not AVAILABLE or its battery is below 30 %. */
public class BoatNotBookableException extends RuntimeException {

  public BoatNotBookableException(String boatCode) {
    super("%s is not available to reserve; pick another boat.".formatted(boatCode));
  }
}
