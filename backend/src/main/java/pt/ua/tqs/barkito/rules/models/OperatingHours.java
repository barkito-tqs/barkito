package pt.ua.tqs.barkito.rules.models;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Objects;

/**
 * The daily operating hours (BR6), during which boats can be reserved and the SLA clock of most
 * tickets runs (BR18). They are set by the client in the rules of use (US-26).
 */
public record OperatingHours(LocalTime opensAt, LocalTime closesAt) {

  /** BR6: boats operate from 08:00 to 22:00 by default. */
  public static final OperatingHours DEFAULT =
      new OperatingHours(LocalTime.of(8, 0), LocalTime.of(22, 0));

  public OperatingHours {
    Objects.requireNonNull(opensAt);
    Objects.requireNonNull(closesAt);
    if (!opensAt.isBefore(closesAt)) {
      throw new IllegalArgumentException("Operating hours must open before they close");
    }
  }

  /** BR6: whether boats operate at this time of day; the closing minute is already closed. */
  public boolean isOpenAt(LocalTime time) {
    return !time.isBefore(opensAt) && time.isBefore(closesAt);
  }

  /**
   * The instant reached by counting {@code duration} from {@code start}, counting only the time
   * within the operating hours of each day in the given zone.
   */
  public Instant addOperatingTime(Instant start, Duration duration, ZoneId zone) {
    ZonedDateTime cursor = start.atZone(zone);
    Duration remaining = duration;
    while (true) {
      ZonedDateTime opening = cursor.with(opensAt);
      ZonedDateTime closing = cursor.with(closesAt);
      if (cursor.isBefore(opening)) {
        cursor = opening;
      } else if (!cursor.isBefore(closing)) {
        cursor = opening.plusDays(1);
        continue;
      }
      Duration leftToday = Duration.between(cursor, closing);
      if (remaining.compareTo(leftToday) <= 0) {
        return cursor.plus(remaining).toInstant();
      }
      remaining = remaining.minus(leftToday);
      cursor = opening.plusDays(1);
    }
  }

  /**
   * US-31: how much of the time from {@code start} to {@code end} falls within the operating hours
   * of each day in the given zone; zero when {@code end} is not after {@code start}.
   */
  public Duration operatingTimeBetween(Instant start, Instant end, ZoneId zone) {
    Duration total = Duration.ZERO;
    LocalDate lastDay = end.atZone(zone).toLocalDate();
    for (LocalDate day = start.atZone(zone).toLocalDate();
        !day.isAfter(lastDay);
        day = day.plusDays(1)) {
      Instant opening = day.atTime(opensAt).atZone(zone).toInstant();
      Instant closing = day.atTime(closesAt).atZone(zone).toInstant();
      Instant from = start.isAfter(opening) ? start : opening;
      Instant to = end.isBefore(closing) ? end : closing;
      if (from.isBefore(to)) {
        total = total.plus(Duration.between(from, to));
      }
    }
    return total;
  }
}
