package pt.ua.tqs.barkito.payments.models;

/** What a money movement of a trip (US-17) or of a reservation (US-19) does. */
public enum PaymentKind {
  /** The deposit authorised on the card when the trip starts (BR13). */
  DEPOSIT,
  /** The part of the deposit taken to pay for the trip. */
  CAPTURE,
  /** The part of the deposit given back to the card. */
  RELEASE,
  /** An off-session charge for what the deposit did not cover (BR2). */
  CHARGE,
  /** The hold fee of a reservation that ended without a trip, charged off-session (BR8). */
  HOLD_FEE
}
