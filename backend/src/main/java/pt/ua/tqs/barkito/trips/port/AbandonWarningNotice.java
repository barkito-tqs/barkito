package pt.ua.tqs.barkito.trips.port;

import java.time.Instant;
import java.util.UUID;

/**
 * BR15: what the end user is told when their boat has been stationary for 5 minutes on a trip: the
 * trip, since when the boat has been stationary, and the recovery fee they will pay if the boat is
 * not moved and the trip ends outside a dock. {@code type} tells it apart from the other notices on
 * the same queue.
 */
public record AbandonWarningNotice(
    String type, UUID tripId, Instant stationarySince, int recoveryFeeCents) {

  public static final String NOTICE_TYPE = "ABANDON_WARNING";

  public AbandonWarningNotice(UUID tripId, Instant stationarySince, int recoveryFeeCents) {
    this(NOTICE_TYPE, tripId, stationarySince, recoveryFeeCents);
  }
}
