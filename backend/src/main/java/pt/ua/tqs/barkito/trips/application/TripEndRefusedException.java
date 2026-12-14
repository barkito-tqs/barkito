package pt.ua.tqs.barkito.trips.application;

import java.util.Optional;
import pt.ua.tqs.barkito.fleet.application.NearestDock;

/** BR14: the trip cannot end in the chosen berth; the nearest dock with a free berth, if any. */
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
      case NOT_MOORED -> "Bring the boat to a dock to end your trip.";
      case WRONG_DOCK ->
          "This berth is not at the dock the boat is at. Choose a berth of that dock.";
      case BERTH_NOT_IN_SERVICE ->
          "This berth is out of service. Choose another free berth to end your trip.";
      case DOCK_FULL -> "This dock is full. End your trip at another dock.";
      case BERTH_TAKEN ->
          "Another boat is moored in this berth. Choose a free berth to end your trip.";
    };
  }

  public TripEndRefusal reason() {
    return reason;
  }

  public Optional<NearestDock> nearestDock() {
    return Optional.ofNullable(nearestDock);
  }
}
