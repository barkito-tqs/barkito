package pt.ua.tqs.barkito.trips.models;

import java.time.LocalDate;
import java.time.Period;
import java.util.Objects;

/**
 * What the reservation rules need to know about a customer: their birth date (BR1), whether they
 * have a valid payment method and how much they owe (BR2). The accounts and payments modules
 * (US-01, US-16, US-17) will provide it; until then a temporary adapter does.
 */
public record CustomerProfile(LocalDate birthDate, boolean validPaymentMethod, long debtCents) {

  /** The profile of any customer the temporary adapter does not know: an adult who can pay. */
  private static final LocalDate ADULT_BIRTH_DATE = LocalDate.of(1990, 1, 1);

  public CustomerProfile {
    Objects.requireNonNull(birthDate);
  }

  public static CustomerProfile eligibleAdult() {
    return new CustomerProfile(ADULT_BIRTH_DATE, true, 0);
  }

  /** Full years of age on the given day. */
  public int ageOn(LocalDate day) {
    return Period.between(birthDate, day).getYears();
  }

  /** BR2: a valid payment method and no outstanding debt. */
  public boolean canPay() {
    return validPaymentMethod && debtCents == 0;
  }
}
