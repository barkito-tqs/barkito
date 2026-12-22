package pt.ua.tqs.barkito.reporting.models;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** The days the KPIs are about, both ends included (US-31). */
public record KpiPeriod(LocalDate from, LocalDate to) {

  /** US-31: a period covers at most a leap year. */
  public static final int MAX_DAYS = 366;

  public KpiPeriod {
    Objects.requireNonNull(from);
    Objects.requireNonNull(to);
  }

  /** Builds a period, checking every limit; throws {@link InvalidKpiPeriodException}. */
  public static KpiPeriod of(LocalDate from, LocalDate to, LocalDate today) {
    KpiPeriod period = new KpiPeriod(from, to);
    if (from.isAfter(to)) {
      throw new InvalidKpiPeriodException("The period must start before it ends.");
    }
    if (to.isAfter(today)) {
      throw new InvalidKpiPeriodException("The period cannot end in the future.");
    }
    if (period.days() > MAX_DAYS) {
      throw new InvalidKpiPeriodException("The period can have at most " + MAX_DAYS + " days.");
    }
    return period;
  }

  /** How many days the period has. */
  public long days() {
    return ChronoUnit.DAYS.between(from, to) + 1;
  }

  /** The weeks of the period, Monday to Sunday, the first and the last cut at its ends. */
  public List<KpiPeriod> weeks() {
    List<KpiPeriod> weeks = new ArrayList<>();
    LocalDate start = from;
    while (!start.isAfter(to)) {
      LocalDate sunday = start.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY));
      weeks.add(new KpiPeriod(start, sunday.isBefore(to) ? sunday : to));
      start = sunday.plusDays(1);
    }
    return weeks;
  }
}
