package pt.ua.tqs.barkito.trips.models;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import pt.ua.tqs.barkito.fleet.models.BoatType;

@Requirement("BRK-56")
class TripPriceTest {

  private static final int MAX_MINUTES = 90;

  @ParameterizedTest(name = "{0} ms → {1} minutes")
  @CsvSource({"0, 1", "60000, 1", "60001, 2", "740000, 13"})
  void everyStartedMinuteCountsFromTheFirst(long millis, int minutes) {
    assertThat(TripPrice.startedMinutes(Duration.ofMillis(millis))).isEqualTo(minutes);
  }

  @ParameterizedTest(name = "{0} for {1} s → {2} cents")
  @CsvSource({
    "STANDARD, 740, 750",
    "STANDARD, 720, 700",
    "STANDARD, 721, 750",
    "STANDARD, 0, 150",
    "XL, 740, 1500",
    "XL, 720, 1400"
  })
  void thePriceIsTheUnlockFeePlusTheStartedMinutes(BoatType type, long seconds, int cents) {
    TripPrice price =
        TripPrice.of(type, Duration.ofSeconds(seconds), MAX_MINUTES, TripPrice.NO_HOLD_FEE);

    assertThat(price.totalCents()).isEqualTo(cents);
  }

  @ParameterizedTest(name = "{0} for {1} s → {2} normal + {3} overtime, {4} cents")
  @CsvSource({
    "STANDARD, 5400, 90, 0, 0", // 90:00 → no overtime
    "STANDARD, 5401, 90, 1, 75", // 90:01 → 1 overtime minute
    "XL, 5401, 90, 1, 150"
  })
  void minutesPastTheMaximumAreOvertime(
      BoatType type, long seconds, int normal, int overtime, int overtimeCents) {
    TripPrice price =
        TripPrice.of(type, Duration.ofSeconds(seconds), MAX_MINUTES, TripPrice.NO_HOLD_FEE);

    assertThat(price.normalMinutes()).isEqualTo(normal);
    assertThat(price.overtimeMinutes()).isEqualTo(overtime);
    assertThat(price.overtimeCents()).isEqualTo(overtimeCents);
    assertThat(price.totalCents())
        .isEqualTo(type.unlockFeeCents() + normal * type.tripCentsPerMinute() + overtimeCents);
  }

  @Test
  void theHoldFeeOfTheReservationIsAddedToTheTrip() {
    TripPrice price = TripPrice.of(BoatType.STANDARD, Duration.ofSeconds(740), MAX_MINUTES, 125);

    assertThat(price).isEqualTo(new TripPrice(100, 13, 650, 0, 0, 125, 0));
    assertThat(price.totalCents()).isEqualTo(875);
  }

  @Test
  void aNegativeDurationOrHoldFeeIsRefused() {
    Duration negative = Duration.ofSeconds(-1);
    Duration minute = Duration.ofMinutes(1);

    assertThatIllegalArgumentException()
        .isThrownBy(
            () -> TripPrice.of(BoatType.STANDARD, negative, MAX_MINUTES, TripPrice.NO_HOLD_FEE));
    assertThatIllegalArgumentException()
        .isThrownBy(() -> TripPrice.of(BoatType.STANDARD, minute, MAX_MINUTES, -1));
  }

  /** BR15: the recovery fee of an abandoned boat is part of what the end user pays. */
  @Test
  @Requirement("BRK-63")
  void recoveryFeeIsPartOfTheTotal() {
    TripPrice price =
        TripPrice.of(BoatType.STANDARD, Duration.ofMinutes(20), MAX_MINUTES, TripPrice.NO_HOLD_FEE)
            .withRecoveryFee(2000);

    assertThat(price.recoveryFeeCents()).isEqualTo(2000);
    assertThat(price.totalCents()).isEqualTo(3100);
  }

  @Test
  @Requirement("BRK-63")
  void withRecoveryFeeRefusesNegative() {
    TripPrice price =
        TripPrice.of(BoatType.STANDARD, Duration.ofMinutes(20), MAX_MINUTES, TripPrice.NO_HOLD_FEE);

    assertThatIllegalArgumentException().isThrownBy(() -> price.withRecoveryFee(-1));
  }
}
