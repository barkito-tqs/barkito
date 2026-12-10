package pt.ua.tqs.barkito.trips.port;

import java.util.UUID;

/**
 * BR7, BR14: what the end user is told when the battery of their boat runs low during the trip: the
 * battery and where to go. {@code type} tells it apart from the other notices on the same queue.
 *
 * @param dock the name of the dock to go to; null with {@link DockAdvice#NONE}
 * @param freeBerths the free berths of that dock; 0 unless {@link
 *     DockAdvice#NEAREST_WITH_FREE_BERTH}
 */
public record LowBatteryNotice(
    String type, UUID tripId, int batteryPercent, DockAdvice advice, String dock, long freeBerths) {

  public static final String NOTICE_TYPE = "LOW_BATTERY";

  /** Where the end user is sent. */
  public enum DockAdvice {
    /** The dock nearest to the boat with a free berth (BR14). */
    NEAREST_WITH_FREE_BERTH,
    /** No dock has a free berth: the nearest one, to wait close to it; the operators are told. */
    NEAREST_FULL,
    /** The boat reported no position: the dock the trip started from. */
    TRIP_START,
    /** Neither the position nor the start dock is known. */
    NONE
  }

  public LowBatteryNotice(
      UUID tripId, int batteryPercent, DockAdvice advice, String dock, long freeBerths) {
    this(NOTICE_TYPE, tripId, batteryPercent, advice, dock, freeBerths);
  }
}
