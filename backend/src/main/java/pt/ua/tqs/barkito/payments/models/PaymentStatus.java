package pt.ua.tqs.barkito.payments.models;

/** Where a money movement stands at the payment gateway. */
public enum PaymentStatus {
  /** Recorded but not yet sent to the gateway, such as a hold fee waiting to be charged. */
  PENDING,
  AUTHORISED,
  CAPTURED,
  RELEASED,
  FAILED
}
