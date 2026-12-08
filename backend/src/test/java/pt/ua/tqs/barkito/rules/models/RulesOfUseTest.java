package pt.ua.tqs.barkito.rules.models;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.LocalTime;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import pt.ua.tqs.barkito.fleet.models.BoatType;

/** US-26: the limits of the rules of use the client manager sets (BR1, BR6, BR8, BR12). */
@Requirement("BRK-68")
class RulesOfUseTest {

  private static final LocalTime EIGHT = LocalTime.of(8, 0);
  private static final LocalTime TWENTY_TWO = LocalTime.of(22, 0);
  private static final Map<BoatType, Integer> CITY_AGES =
      Map.of(BoatType.STANDARD, 18, BoatType.XL, 21);

  @ParameterizedTest(name = "maximum {0} min -> accepted {1}")
  @CsvSource({"10, false", "11, true"})
  void theMaximumMustBeLongerThanTheFirstWarning(int max, boolean accepted) {
    if (accepted) {
      assertThat(RulesOfUse.of(max, EIGHT, TWENTY_TWO, CITY_AGES).maxTripMinutes()).isEqualTo(max);
    } else {
      assertThatThrownBy(() -> RulesOfUse.of(max, EIGHT, TWENTY_TWO, CITY_AGES))
          .isInstanceOf(InvalidRulesOfUseException.class);
    }
  }

  @ParameterizedTest(name = "opens {0}, closes {1} -> refused")
  @CsvSource({"22:00, 22:00", "22:00, 08:00", "08:00, 00:00"})
  void opensMustBeBeforeCloses(String opens, String closes) {
    assertThatThrownBy(
            () -> RulesOfUse.of(90, LocalTime.parse(opens), LocalTime.parse(closes), CITY_AGES))
        .isInstanceOf(InvalidRulesOfUseException.class);
  }

  @ParameterizedTest(name = "opens {0}, closes {1} -> accepted {2}")
  @CsvSource({"08:00, 08:15, false", "08:00, 08:16, true"})
  void theHoursMustLeaveTimeToReserve(String opens, String closes, boolean accepted) {
    LocalTime opensAt = LocalTime.parse(opens);
    LocalTime closesAt = LocalTime.parse(closes);
    if (accepted) {
      assertThat(RulesOfUse.of(90, opensAt, closesAt, CITY_AGES).operatingHours())
          .isEqualTo(new OperatingHours(opensAt, closesAt));
    } else {
      assertThatThrownBy(() -> RulesOfUse.of(90, opensAt, closesAt, CITY_AGES))
          .isInstanceOf(InvalidRulesOfUseException.class);
    }
  }

  @ParameterizedTest(name = "minimum age {0} -> accepted {1}")
  @CsvSource({"15, false", "16, true"})
  void theMinimumAgeIsAtLeast16(int age, boolean accepted) {
    Map<BoatType, Integer> ages = Map.of(BoatType.STANDARD, age, BoatType.XL, 21);
    if (accepted) {
      assertThat(RulesOfUse.of(90, EIGHT, TWENTY_TWO, ages).minDriverAge(BoatType.STANDARD))
          .isEqualTo(age);
    } else {
      assertThatThrownBy(() -> RulesOfUse.of(90, EIGHT, TWENTY_TWO, ages))
          .isInstanceOf(InvalidRulesOfUseException.class);
    }
  }

  @Test
  void bothBoatTypesNeedAMinimumAge() {
    Map<BoatType, Integer> onlyStandard = Map.of(BoatType.STANDARD, 18);
    assertThatThrownBy(() -> RulesOfUse.of(90, EIGHT, TWENTY_TWO, onlyStandard))
        .isInstanceOf(InvalidRulesOfUseException.class);
  }

  @Test
  void reservationsCloseOneHoldBeforeClosing() {
    RulesOfUse rules = RulesOfUse.of(90, EIGHT, LocalTime.of(20, 0), CITY_AGES);

    assertThat(rules.lastReservationAt()).isEqualTo(LocalTime.of(19, 45));
  }

  @Test
  void theDefaultsAreTheCitysRules() {
    RulesOfUse rules = RulesOfUse.DEFAULT;

    assertThat(rules.maxTripMinutes()).isEqualTo(90);
    assertThat(rules.operatingHours()).isEqualTo(new OperatingHours(EIGHT, TWENTY_TWO));
    assertThat(rules.minDriverAge(BoatType.STANDARD)).isEqualTo(18);
    assertThat(rules.minDriverAge(BoatType.XL)).isEqualTo(21);
  }
}
