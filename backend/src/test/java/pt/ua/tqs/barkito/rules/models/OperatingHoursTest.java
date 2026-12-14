package pt.ua.tqs.barkito.rules.models;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** US-31: the time between two moments that falls within the operating hours (BR6, BR18). */
@Requirement("BRK-73")
class OperatingHoursTest {

  private static final ZoneId ZONE = ZoneId.of("Europe/Lisbon");

  private static Instant at(String localDateTime) {
    return LocalDateTime.parse(localDateTime).atZone(ZONE).toInstant();
  }

  @ParameterizedTest(name = "{0} to {1} -> {2}")
  @CsvSource({
    // the same day
    "2026-11-26T10:00, 2026-11-26T11:30, PT1H30M",
    "2026-11-26T08:00, 2026-11-26T22:00, PT14H",
    // over the night, and over a whole day
    "2026-11-26T21:00, 2026-11-27T09:00, PT2H",
    "2026-11-26T21:00, 2026-11-28T09:00, PT16H",
    // outside the operating hours
    "2026-11-26T06:00, 2026-11-26T09:00, PT1H",
    "2026-11-26T21:30, 2026-11-26T23:00, PT30M",
    "2026-11-26T22:00, 2026-11-27T08:00, PT0S",
    // the night the clocks change
    "2027-03-27T21:00, 2027-03-28T09:00, PT2H",
    // nothing between
    "2026-11-26T10:00, 2026-11-26T10:00, PT0S",
    "2026-11-26T11:00, 2026-11-26T10:00, PT0S"
  })
  void onlyTheTimeWithinTheOperatingHoursCounts(String start, String end, Duration expected) {
    assertThat(OperatingHours.DEFAULT.operatingTimeBetween(at(start), at(end), ZONE))
        .isEqualTo(expected);
  }
}
