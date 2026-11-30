package pt.ua.tqs.barkito.payments.models;

/** Where a money movement stands at the payment gateway. */
public enum PaymentStatus {
  AUTHORISED,
  CAPTURED,
  RELEASED,
  FAILED
}
