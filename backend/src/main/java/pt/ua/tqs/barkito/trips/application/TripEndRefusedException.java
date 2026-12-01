package pt.ua.tqs.barkito.trips.application;

import java.util.Optional;
import pt.ua.tqs.barkito.fleet.application.NearestDock;

/** BR14: the trip cannot end where the boat is; the nearest dock with a free berth, if any. */
public class TripEndRefusedException extends RuntimeException {

  private final TripEndRefusal reason;
  private final transient NearestDock nearestDock;

  public TripEndRefusedException(TripEndRefusal reason, Optional<NearestDock> nearestDock) {
    super(messageFor(reason));
    this.reason = reason;
    this.nearestDock = nearestDock.orElse(null);
  }

  private static String messageFor(TripEndRefusal reason) {
    return switch (reason) {
      case NOT_MOORED -> "Moor the boat in a free berth of a dock to end your trip.";
      case BERTH_NOT_IN_SERVICE ->
          "This berth is out of service. Moor the boat in another free berth to end your trip.";
      case BERTH_TAKEN ->
          "Another boat is moored in this berth. Moor in a free berth to end your trip.";
    };
  }

  public TripEndRefusal reason() {
    return reason;
  }

  public Optional<NearestDock> nearestDock() {
    return Optional.ofNullable(nearestDock);
  }
}
