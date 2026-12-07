package pt.ua.tqs.barkito.trips.port;

/** The boat did not answer the command in time, or could not be reached; nothing is known. */
public class BoatCommandTimeoutException extends RuntimeException {

  public BoatCommandTimeoutException(String boatCode, String command) {
    super("%s did not answer the %s command in time. Try again.".formatted(boatCode, command));
  }
}
