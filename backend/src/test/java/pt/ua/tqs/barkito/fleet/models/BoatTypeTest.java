package pt.ua.tqs.barkito.fleet.models;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class BoatTypeTest {

  @ParameterizedTest
  @CsvSource({"STANDARD, 25", "XL, 50"})
  void eachTypeHasItsHoldPricePerMinute(BoatType type, int cents) {
    assertThat(type.holdCentsPerMinute()).isEqualTo(cents);
  }
}
