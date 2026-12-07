package pt.ua.tqs.barkito.rules.models;

import java.time.Duration;
import java.time.LocalTime;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import pt.ua.tqs.barkito.fleet.models.BoatType;

/**
 * The rules of use the client manager sets (US-26): the maximum trip duration (BR12), the operating
 * hours (BR6) and the minimum age of the driver of each boat type (BR1).
 */
public record RulesOfUse(
    int maxTripMinutes, OperatingHours operatingHours, Map<BoatType, Integer> minDriverAge) {

  /** BR12: a trip lasts at most 90 minutes by default. */
  public static final int DEFAULT_MAX_TRIP_MINUTES = 90;

  /**
   * BR12: the first overtime warning comes 10 minutes before the maximum, so the maximum must be
   * longer (exclusive floor).
   */
  public static final int MAX_TRIP_MINUTES_FLOOR = 10;

  /** BR8: a reservation holds the boat for 15 minutes, so reservations close one hold early. */
  public static final Duration RESERVATION_HOLD = Duration.ofMinutes(15);

  /** BR1: no driver may be younger than 16, whatever the client sets (inclusive floor). */
  public static final int MIN_DRIVER_AGE_FLOOR = 16;

  /** BR1: the default minimum age of the driver of a Standard boat. */
  private static final int DEFAULT_STANDARD_MIN_AGE = 18;

  /** BR1: the default minimum age of the driver of an XL boat. */
  private static final int DEFAULT_XL_MIN_AGE = 21;

  /** The city's rules, in force until the client manager changes them. */
  public static final RulesOfUse DEFAULT =
      new RulesOfUse(
          DEFAULT_MAX_TRIP_MINUTES,
          OperatingHours.DEFAULT,
          Map.of(BoatType.STANDARD, DEFAULT_STANDARD_MIN_AGE, BoatType.XL, DEFAULT_XL_MIN_AGE));

  public RulesOfUse {
    Objects.requireNonNull(operatingHours);
    minDriverAge = Map.copyOf(Objects.requireNonNull(minDriverAge));
  }

  /** Builds rules of use, checking every limit; throws {@link InvalidRulesOfUseException}. */
  public static RulesOfUse of(
      int maxTripMinutes,
      LocalTime opensAt,
      LocalTime closesAt,
      Map<BoatType, Integer> minDriverAge) {
    Objects.requireNonNull(opensAt);
    Objects.requireNonNull(closesAt);
    Objects.requireNonNull(minDriverAge);
    if (maxTripMinutes <= MAX_TRIP_MINUTES_FLOOR) {
      throw new InvalidRulesOfUseException(
          "The maximum trip duration must be more than " + MAX_TRIP_MINUTES_FLOOR + " minutes.");
    }
    if (!opensAt.isBefore(closesAt)) {
      throw new InvalidRulesOfUseException(
          "The operating hours must open before they close, on the same day.");
    }
    if (Duration.between(opensAt, closesAt).compareTo(RESERVATION_HOLD) <= 0) {
      throw new InvalidRulesOfUseException(
          "The operating hours must last more than "
              + RESERVATION_HOLD.toMinutes()
              + " minutes, to leave time to reserve.");
    }
    Map<BoatType, Integer> ages = new EnumMap<>(BoatType.class);
    for (BoatType type : BoatType.values()) {
      Integer age = minDriverAge.get(type);
      if (age == null) {
        throw new InvalidRulesOfUseException("The minimum driver age of " + type + " is missing.");
      }
      if (age < MIN_DRIVER_AGE_FLOOR) {
        throw new InvalidRulesOfUseException(
            "The minimum driver age must be at least " + MIN_DRIVER_AGE_FLOOR + ".");
      }
      ages.put(type, age);
    }
    return new RulesOfUse(maxTripMinutes, new OperatingHours(opensAt, closesAt), ages);
  }

  /** BR1: the minimum age of the driver of a boat of this type. */
  public int minDriverAge(BoatType type) {
    return minDriverAge.get(type);
  }

  /** BR6: the last minute a reservation is accepted, one hold before closing (BR8). */
  public LocalTime lastReservationAt() {
    return operatingHours.closesAt().minus(RESERVATION_HOLD);
  }
}
