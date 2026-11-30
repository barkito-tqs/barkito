package pt.ua.tqs.barkito.payments.models;

/** A card setup that did not succeed or does not belong to the end user who sent it (US-16). */
public class CardSetupRefusedException extends RuntimeException {

  public CardSetupRefusedException(String message) {
    super(message);
  }
}
