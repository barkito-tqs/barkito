package pt.ua.tqs.barkito.trips.port;

/** The boat answered that it did not carry out the command, with its reason. */
public class BoatCommandRejectedException extends RuntimeException {

  private final String reason;

  public BoatCommandRejectedException(String boatCode, String command, String reason) {
    super("%s refused to %s: %s.".formatted(boatCode, command, reason));
    this.reason = reason;
  }

  /** The boat's reason, in UPPER_SNAKE_CASE, for example NOT_AT_HUB. */
  public String reason() {
    return reason;
  }
}
