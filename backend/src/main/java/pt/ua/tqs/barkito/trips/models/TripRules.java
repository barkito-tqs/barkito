package pt.ua.tqs.barkito.trips.models;

import java.time.Duration;

/**
 * BR12: a trip lasts at most {@code maxMinutes}; every started minute past it is overtime. The end
 * user is warned {@link #WARNING_BEFORE_MAX} before the maximum and again when it is reached.
 *
 * @param maxMinutes the maximum duration of a trip, in minutes
 */
public record TripRules(int maxMinutes) {

  /** BR12: the maximum duration of a trip when none is configured. */
  public static final int DEFAULT_MAX_MINUTES = 90;

  /** BR12: how long before the maximum the end user gets the first warning. */
  public static final Duration WARNING_BEFORE_MAX = Duration.ofMinutes(10);

  /** The rules of BR12 with the default maximum. */
  public static final TripRules DEFAULT = new TripRules(DEFAULT_MAX_MINUTES);

  /** Refuses a maximum that leaves no time before the first warning. */
  public TripRules {
    if (maxMinutes <= WARNING_BEFORE_MAX.toMinutes()) {
      throw new IllegalArgumentException(
          "The maximum trip duration must be longer than %d minutes: %d"
              .formatted(WARNING_BEFORE_MAX.toMinutes(), maxMinutes));
    }
  }
}
