package pt.ua.tqs.barkito.trips.models;

import java.time.LocalDate;
import java.time.Period;
import java.util.Objects;

/**
 * What the reservation rules need to know about a customer besides their account: their birth date
 * (BR1). The payment method and the debt (BR2) are checked by the accounts module.
 */
public record CustomerProfile(LocalDate birthDate) {

  public CustomerProfile {
    Objects.requireNonNull(birthDate);
  }

  /** Full years of age on the given day. */
  public int ageOn(LocalDate day) {
    return Period.between(birthDate, day).getYears();
  }
}
