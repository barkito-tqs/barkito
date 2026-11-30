package pt.ua.tqs.barkito.trips.controller;

import java.util.UUID;
import pt.ua.tqs.barkito.fleet.application.NearestDock;

/** The nearest dock with a free berth, shown when a trip cannot end where the boat is (BR14). */
public record NearestDockResponse(
    UUID dockId,
    String name,
    double latitude,
    double longitude,
    long freeBerths,
    long distanceMetres) {

  static NearestDockResponse from(NearestDock nearest) {
    return new NearestDockResponse(
        nearest.dock().id(),
        nearest.dock().name(),
        nearest.dock().position().latitude(),
        nearest.dock().position().longitude(),
        nearest.freeBerths(),
        Math.round(nearest.distanceMetres()));
  }
}
