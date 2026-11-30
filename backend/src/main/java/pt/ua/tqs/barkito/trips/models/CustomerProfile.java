package pt.ua.tqs.barkito.trips.models;

import java.time.LocalDate;
import java.time.Period;
import java.util.Objects;

/**
 * What the reservation rules need to know about a customer besides their account: their birth date
 * (BR1). The payment method and the debt (BR2) are checked by the accounts module. The accounts
 * module will provide the birth date with the profile (US-01); until then a temporary adapter does.
 */
public record CustomerProfile(LocalDate birthDate) {

  /** The profile of any customer the temporary adapter does not know: an adult. */
  private static final LocalDate ADULT_BIRTH_DATE = LocalDate.of(1990, 1, 1);

  public CustomerProfile {
    Objects.requireNonNull(birthDate);
  }

  public static CustomerProfile eligibleAdult() {
    return new CustomerProfile(ADULT_BIRTH_DATE);
  }

  /** Full years of age on the given day. */
  public int ageOn(LocalDate day) {
    return Period.between(birthDate, day).getYears();
  }
}
