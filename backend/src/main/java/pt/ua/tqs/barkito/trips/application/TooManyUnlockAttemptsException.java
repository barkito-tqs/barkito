package pt.ua.tqs.barkito.trips.application;

/**
 * US-12: the account typed too many invalid unlock codes lately, so it waits before trying again.
 * It slows down guessing the six digits of a boat it is not standing next to.
 */
public class TooManyUnlockAttemptsException extends RuntimeException {

  public TooManyUnlockAttemptsException() {
    super("Too many invalid codes. Try again in a few minutes.");
  }
}
