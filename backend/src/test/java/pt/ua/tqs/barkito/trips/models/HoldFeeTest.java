package pt.ua.tqs.barkito.trips.models;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import pt.ua.tqs.barkito.fleet.models.BoatType;

@Requirement("BRK-57")
class HoldFeeTest {

  @ParameterizedTest(name = "{0} s held → {1} minutes")
  @CsvSource({"0, 1", "1, 1", "60, 1", "61, 2", "260, 5", "899, 15", "900, 15", "3600, 15"})
  void everyStartedMinuteCountsFromTheFirstUpToFifteen(long seconds, int minutes) {
    assertThat(HoldFee.startedMinutes(Duration.ofSeconds(seconds))).isEqualTo(minutes);
  }

  @Test
  void aFractionOfASecondStartsTheNextMinute() {
    assertThat(HoldFee.startedMinutes(Duration.ofMillis(60_001))).isEqualTo(2);
  }

  @ParameterizedTest(name = "{0} held {1} s → {2} cents")
  @CsvSource({"STANDARD, 1, 25", "STANDARD, 260, 125", "XL, 260, 250", "STANDARD, 899, 375"})
  void theFeeIsTheStartedMinutesTimesThePricePerMinute(BoatType type, long seconds, int cents) {
    assertThat(HoldFee.cents(type, Duration.ofSeconds(seconds))).isEqualTo(cents);
  }

  @ParameterizedTest(name = "{0} → {1} cents")
  @CsvSource({"STANDARD, 375", "XL, 750"})
  void theMaximumIsFifteenMinutes(BoatType type, int cents) {
    assertThat(HoldFee.maxCents(type)).isEqualTo(cents);
  }
}
