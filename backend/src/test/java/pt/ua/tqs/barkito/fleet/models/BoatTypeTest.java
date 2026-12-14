package pt.ua.tqs.barkito.fleet.models;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@Requirement("BRK-57")
class BoatTypeTest {

  @ParameterizedTest
  @CsvSource({"STANDARD, 25", "XL, 50"})
  void eachTypeHasItsHoldPricePerMinute(BoatType type, int cents) {
    assertThat(type.holdCentsPerMinute()).isEqualTo(cents);
  }

  /** BR15: the recovery fee charged when a boat of this type is abandoned outside a dock. */
  @ParameterizedTest
  @CsvSource({"STANDARD, 2000", "XL, 4000"})
  @Requirement("BRK-63")
  void recoveryFeePerType(BoatType type, int cents) {
    assertThat(type.recoveryFeeCents()).isEqualTo(cents);
  }
}
