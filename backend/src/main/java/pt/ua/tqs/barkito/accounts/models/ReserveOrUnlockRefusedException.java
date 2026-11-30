package pt.ua.tqs.barkito.accounts.models;

/** BR2: the account has no valid payment method or has a pending debt. */
public class ReserveOrUnlockRefusedException extends RuntimeException {

  public ReserveOrUnlockRefusedException(String message) {
    super(message);
  }
}
