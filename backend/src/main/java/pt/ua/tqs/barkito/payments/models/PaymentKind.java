package pt.ua.tqs.barkito.payments.models;

/** What a money movement of a trip does (US-17). */
public enum PaymentKind {
  /** The deposit authorised on the card when the trip starts (BR13). */
  DEPOSIT,
  /** The part of the deposit taken to pay for the trip. */
  CAPTURE,
  /** The part of the deposit given back to the card. */
  RELEASE,
  /** An off-session charge for what the deposit did not cover (BR2). */
  CHARGE
}
