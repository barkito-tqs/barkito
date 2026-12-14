package pt.ua.tqs.barkito.trips.models;

import java.time.Duration;
import pt.ua.tqs.barkito.fleet.models.BoatType;

/**
 * BR11: the price of a trip is the unlock fee of its boat type plus the price of each started
 * minute, at least one. BR12: the minutes past the maximum duration of the trip are overtime, at
 * the overtime price of the boat type. BR8: a trip that started from a reservation also pays its
 * hold fee. BR15: a trip that ended abandoned outside a dock also pays the recovery fee of its boat
 * type. All amounts are in cents.
 *
 * @param unlockCents the unlock fee of the boat type
 * @param normalMinutes the started minutes of the trip up to its maximum
 * @param minutesCents the price of those minutes
 * @param overtimeMinutes the started minutes of the trip past its maximum
 * @param overtimeCents the price of those minutes
 * @param holdFeeCents the hold fee of the reservation the trip started from, 0 without one
 * @param recoveryFeeCents the recovery fee of an abandoned trip, 0 unless it ended outside a dock
 */
public record TripPrice(
    int unlockCents,
    int normalMinutes,
    int minutesCents,
    int overtimeMinutes,
    int overtimeCents,
    int holdFeeCents,
    int recoveryFeeCents) {

  /** The hold fee of a trip that did not start from a reservation. */
  public static final int NO_HOLD_FEE = 0;

  /** The recovery fee of a trip that was not abandoned outside a dock. */
  public static final int NO_RECOVERY_FEE = 0;

  private static final long MILLIS_PER_MINUTE = Duration.ofMinutes(1).toMillis();

  /**
   * The price of a trip on a boat of {@code type} that lasted {@code duration}, with a maximum of
   * {@code maxMinutes} before overtime. The recovery fee is {@link #NO_RECOVERY_FEE}: a trip ended
   * normally is not charged one.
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
        holdFeeCents,
        NO_RECOVERY_FEE);
  }

  /** The started minutes of {@code duration}, at least 1: 12 min 20 s counts as 13 (BR11). */
  public static int startedMinutes(Duration duration) {
    if (duration.isNegative()) {
      throw new IllegalArgumentException("A trip cannot last a negative time: " + duration);
    }
    long started = Math.ceilDiv(duration.toMillis(), MILLIS_PER_MINUTE);
    return Math.toIntExact(Math.max(1, started));
  }

  /** BR15: this price with the recovery fee of an abandoned trip; refused when negative. */
  public TripPrice withRecoveryFee(int cents) {
    if (cents < 0) {
      throw new IllegalArgumentException("A recovery fee cannot be negative: " + cents);
    }
    return new TripPrice(
        unlockCents,
        normalMinutes,
        minutesCents,
        overtimeMinutes,
        overtimeCents,
        holdFeeCents,
        cents);
  }

  /** What the end user pays for the trip. */
  public int totalCents() {
    return unlockCents + minutesCents + overtimeCents + holdFeeCents + recoveryFeeCents;
  }
}
