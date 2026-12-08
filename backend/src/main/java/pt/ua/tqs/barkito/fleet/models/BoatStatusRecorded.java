package pt.ua.tqs.barkito.fleet.models;

import java.util.Objects;

/**
 * Published by the fleet whenever it records a telemetry reading of a boat, whether or not its
 * state changed, so that the operator dashboard can show the latest battery level (US-30).
 */
public record BoatStatusRecorded(Boat boat) {

  public BoatStatusRecorded {
    Objects.requireNonNull(boat);
  }
}
