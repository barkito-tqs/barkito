package pt.ua.tqs.barkito.fleet.controller;

import java.util.List;
import java.util.UUID;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;

/** The latest telemetry reading of a boat. Dock, latitude and longitude are null when unknown. */
public record BoatStatusResponse(
    int batteryPercent,
    UUID dockId,
    Double latitude,
    Double longitude,
    boolean locked,
    boolean pluggedIn,
    List<String> faults) {

  static BoatStatusResponse from(BoatStatus status) {
    Double latitude = status.position() == null ? null : status.position().latitude();
    Double longitude = status.position() == null ? null : status.position().longitude();
    return new BoatStatusResponse(
        status.batteryPercent(),
        status.dockId(),
        latitude,
        longitude,
        status.locked(),
        status.pluggedIn(),
        status.faults());
  }
}
