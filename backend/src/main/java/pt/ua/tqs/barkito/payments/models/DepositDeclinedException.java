package pt.ua.tqs.barkito.payments.models;

/** The card declined the deposit of a trip (BR13), so the boat cannot be unlocked. */
public class DepositDeclinedException extends RuntimeException {

  public DepositDeclinedException(String message) {
    super(message);
  }
}
