package pt.ua.tqs.barkito.rules.models;

/** Rules of use that break one of their limits (US-26). */
public class InvalidRulesOfUseException extends RuntimeException {

  InvalidRulesOfUseException(String message) {
    super(message);
  }
}
