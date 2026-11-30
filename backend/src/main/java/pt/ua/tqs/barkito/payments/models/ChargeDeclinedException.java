package pt.ua.tqs.barkito.payments.models;

/**
 * The card declined an off-session charge (US-17), so no money moved and the amount becomes debt
 * (BR2). Any other failure of a charge is a {@link PaymentGatewayException}, because the charge may
 * have gone through.
 */
public class ChargeDeclinedException extends RuntimeException {

  public ChargeDeclinedException(String message) {
    super(message);
  }
}
