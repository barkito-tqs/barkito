package pt.ua.tqs.barkito.trips.application;

/** US-12: another user reserved the boat, which stays RESERVED for them. */
public class BoatReservedException extends RuntimeException {

  public BoatReservedException(String boatCode) {
    super("%s is reserved by another user; pick another boat.".formatted(boatCode));
  }
}
