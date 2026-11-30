package pt.ua.tqs.barkito.trips.models;

import java.time.Duration;
import pt.ua.tqs.barkito.fleet.models.BoatType;

/**
 * BR11: a trip costs the unlock fee of its boat type plus a price for every started minute.
 * Overtime (BR12) and the hold fee of a reservation (BR8) are added by US-20 and US-18.
 */
public final class TripPrice {

  private static final long MILLIS_PER_MINUTE = Duration.ofMinutes(1).toMillis();

  private TripPrice() {}

  /** The started minutes of {@code duration}: 12 min 20 s counts as 13. */
  private static long startedMinutes(Duration duration) {
    return Math.ceilDiv(duration.toMillis(), MILLIS_PER_MINUTE);
  }

  /** The price in cents of a trip on a boat of {@code type} that lasted {@code duration}. */
  public static int cents(BoatType type, Duration duration) {
    return Math.toIntExact(
        type.unlockFeeCents() + startedMinutes(duration) * type.tripCentsPerMinute());
  }
}
