package pt.ua.tqs.barkito.trips.port;

import java.util.UUID;
import pt.ua.tqs.barkito.trips.models.TripEndReason;

/**
 * BR16: what the end user is told when their trip ended on the canal: the trip, why it ended and
 * the price in cents. {@code type} tells it apart from the other notices on the same queue.
 */
public record TripEndedNotice(String type, UUID tripId, TripEndReason reason, int priceCents) {

  public static final String NOTICE_TYPE = "TRIP_ENDED";

  public TripEndedNotice(UUID tripId, TripEndReason reason, int priceCents) {
    this(NOTICE_TYPE, tripId, reason, priceCents);
  }
}
