package pt.ua.tqs.barkito.trips.models;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import pt.ua.tqs.barkito.fleet.models.BoatType;

/** BR11: trip price = unlock fee + price per started minute. */
class TripPriceTest {

  @ParameterizedTest(name = "{0} for {1} s costs {2} cents")
  @CsvSource({
    "STANDARD, 740, 750",
    "STANDARD, 720, 700",
    "STANDARD, 721, 750",
    "STANDARD, 1, 150",
    "XL, 740, 1500",
    "XL, 720, 1400"
  })
  void chargesTheUnlockFeeAndEveryStartedMinute(BoatType type, long seconds, int cents) {
    assertThat(TripPrice.cents(type, Duration.ofSeconds(seconds))).isEqualTo(cents);
  }
}
