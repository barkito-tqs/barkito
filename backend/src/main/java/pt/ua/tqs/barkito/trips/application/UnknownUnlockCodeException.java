package pt.ua.tqs.barkito.trips.application;

/** US-12: no boat carries this unlock code, so no unlock command is sent. */
public class UnknownUnlockCodeException extends RuntimeException {

  public UnknownUnlockCodeException() {
    super("No boat has this code. Check the code printed below the QR code.");
  }
}
