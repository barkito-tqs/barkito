package pt.ua.tqs.barkito.payments.models;

import java.time.YearMonth;

/**
 * What the end user sees of a saved payment method. It is read from the payment gateway every time;
 * Barkito stores only the payment method's id (US-16).
 */
public record CardSummary(String brand, String last4, int expiryMonth, int expiryYear) {

  /** The last month the card can be charged in. */
  public YearMonth expiry() {
    return YearMonth.of(expiryYear, expiryMonth);
  }
}
