package pt.ua.tqs.barkito.trips.models;

import java.time.Duration;
import pt.ua.tqs.barkito.fleet.models.BoatType;

/**
 * BR11: the price of a trip is the unlock fee of its boat type plus the price of each started
 * minute, at least one. BR12: the minutes past the maximum duration of the trip are overtime, at
 * the overtime price of the boat type. BR8: a trip that started from a reservation also pays its
 * hold fee. All amounts are in cents.
 *
 * @param unlockCents the unlock fee of the boat type
 * @param normalMinutes the started minutes of the trip up to its maximum
 * @param minutesCents the price of those minutes
 * @param overtimeMinutes the started minutes of the trip past its maximum
 * @param overtimeCents the price of those minutes
 * @param holdFeeCents the hold fee of the reservation the trip started from, 0 without one
 */
public record TripPrice(
    int unlockCents,
    int normalMinutes,
    int minutesCents,
    int overtimeMinutes,
    int overtimeCents,
    int holdFeeCents) {

  /** The hold fee of a trip that did not start from a reservation. */
  public static final int NO_HOLD_FEE = 0;

  private static final long MILLIS_PER_MINUTE = Duration.ofMinutes(1).toMillis();

  /**
   * The price of a trip on a boat of {@code type} that lasted {@code duration}, with a maximum of
   * {@code maxMinutes} before overtime.
   */
  public static TripPrice of(BoatType type, Duration duration, int maxMinutes, int holdFeeCents) {
    if (holdFeeCents < 0) {
      throw new IllegalArgumentException("A hold fee cannot be negative: " + holdFeeCents);
    }
    int started = startedMinutes(duration);
    int normal = Math.min(started, maxMinutes);
    int overtime = Math.max(0, started - maxMinutes);
    return new TripPrice(
        type.unlockFeeCents(),
        normal,
        normal * type.tripCentsPerMinute(),
        overtime,
        overtime * type.overtimeCentsPerMinute(),
        holdFeeCents);
  }

  /** The started minutes of {@code duration}, at least 1: 12 min 20 s counts as 13 (BR11). */
  public static int startedMinutes(Duration duration) {
    if (duration.isNegative()) {
      throw new IllegalArgumentException("A trip cannot last a negative time: " + duration);
    }
    long started = Math.ceilDiv(duration.toMillis(), MILLIS_PER_MINUTE);
    return Math.toIntExact(Math.max(1, started));
  }

  /** What the end user pays for the trip. */
  public int totalCents() {
    return unlockCents + minutesCents + overtimeCents + holdFeeCents;
  }
}
