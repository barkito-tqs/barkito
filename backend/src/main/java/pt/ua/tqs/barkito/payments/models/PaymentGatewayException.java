package pt.ua.tqs.barkito.payments.models;

/** The payment gateway could not be reached or failed to answer. */
public class PaymentGatewayException extends RuntimeException {

  public PaymentGatewayException(String message, Throwable cause) {
    super(message, cause);
  }
}
