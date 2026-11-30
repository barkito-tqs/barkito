package pt.ua.tqs.barkito.trips.models;

import java.time.Duration;
import pt.ua.tqs.barkito.fleet.models.BoatType;

/**
 * BR8: a reservation is charged per started minute of hold, at the price of its boat type, from the
 * first minute up to the {@value #MAX_MINUTES} minutes of the hold.
 */
public final class HoldFee {

  /** The longest hold, so the most a reservation is charged (BR8). */
  public static final int MAX_MINUTES = 15;

  private static final long MILLIS_PER_MINUTE = Duration.ofMinutes(1).toMillis();

  private HoldFee() {}

  /** The started minutes of {@code held}: at least 1 and at most {@value #MAX_MINUTES}. */
  public static int startedMinutes(Duration held) {
    long started = Math.ceilDiv(held.toMillis(), MILLIS_PER_MINUTE);
    return (int) Math.clamp(started, 1, MAX_MINUTES);
  }

  /** The hold fee in cents for a boat of {@code type} held for {@code held}. */
  public static int cents(BoatType type, Duration held) {
    return startedMinutes(held) * type.holdCentsPerMinute();
  }

  /** The fee of a full hold, paid by an expired reservation (BR8). */
  public static int maxCents(BoatType type) {
    return MAX_MINUTES * type.holdCentsPerMinute();
  }
}
