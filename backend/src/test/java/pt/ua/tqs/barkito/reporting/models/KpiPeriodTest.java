package pt.ua.tqs.barkito.reporting.models;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** US-31: the period the client manager chooses. */
@Requirement("BRK-73")
class KpiPeriodTest {

  private static final LocalDate TODAY = LocalDate.of(2026, 12, 14);

  @ParameterizedTest(name = "{0} to {1} -> accepted {2}")
  @CsvSource({
    "2026-12-14, 2026-12-14, true",
    "2026-12-14, 2026-12-13, false",
    "2026-12-14, 2026-12-15, false",
    // 366 days and 367 days, both ends included
    "2025-12-14, 2026-12-14, true",
    "2025-12-13, 2026-12-14, false"
  })
  void thePeriodEndsByTodayAndLastsAtMost366Days(LocalDate from, LocalDate to, boolean accepted) {
    if (accepted) {
      assertThat(KpiPeriod.of(from, to, TODAY)).isEqualTo(new KpiPeriod(from, to));
    } else {
      assertThatThrownBy(() -> KpiPeriod.of(from, to, TODAY))
          .isInstanceOf(InvalidKpiPeriodException.class);
    }
  }

  @Test
  void theWeeksRunFromMondayToSundayCutAtTheEndsOfThePeriod() {
    // a Wednesday to a Tuesday
    KpiPeriod period = new KpiPeriod(LocalDate.of(2026, 11, 25), LocalDate.of(2026, 12, 8));

    assertThat(period.weeks())
        .containsExactly(
            new KpiPeriod(LocalDate.of(2026, 11, 25), LocalDate.of(2026, 11, 29)),
            new KpiPeriod(LocalDate.of(2026, 11, 30), LocalDate.of(2026, 12, 6)),
            new KpiPeriod(LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 8)));
  }
}
