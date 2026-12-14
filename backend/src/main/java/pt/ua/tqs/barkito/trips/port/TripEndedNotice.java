package pt.ua.tqs.barkito.trips.port;

import java.util.UUID;
import pt.ua.tqs.barkito.trips.models.TripEndReason;
import pt.ua.tqs.barkito.trips.models.TripPrice;

/**
 * What the end user is told when their trip ended without them ending it at a berth: the trip, why
 * it ended, the price in cents and the recovery fee of an abandoned trip (BR15), zero otherwise
 * (BR16). {@code type} tells it apart from the other notices on the same queue.
 */
public record TripEndedNotice(
    String type, UUID tripId, TripEndReason reason, int priceCents, int recoveryFeeCents) {

  public static final String NOTICE_TYPE = "TRIP_ENDED";

  /** BR16: a trip that ends on the canal carries no recovery fee. */
  public TripEndedNotice(UUID tripId, TripEndReason reason, int priceCents) {
    this(NOTICE_TYPE, tripId, reason, priceCents, TripPrice.NO_RECOVERY_FEE);
  }

  /** BR15: a trip that ends abandoned carries the recovery fee its boat type pays. */
  public TripEndedNotice(UUID tripId, TripEndReason reason, int priceCents, int recoveryFeeCents) {
    this(NOTICE_TYPE, tripId, reason, priceCents, recoveryFeeCents);
  }
}
