package pt.ua.tqs.barkito.fleet.controller;

import java.util.UUID;
import pt.ua.tqs.barkito.fleet.application.DockBerths;
import pt.ua.tqs.barkito.fleet.models.Dock;

/** A dock with its physical berths, its berth limit, its boats and its free berths (US-27). */
public record DockBerthsResponse(
    UUID id,
    String name,
    String district,
    int berthCount,
    int berthLimit,
    long mooredBoats,
    long freeBerths) {

  static DockBerthsResponse from(DockBerths berths) {
    Dock dock = berths.details().dock();
    return new DockBerthsResponse(
        dock.id(),
        dock.name(),
        dock.district(),
        berths.details().berths().size(),
        dock.berthLimit(),
        berths.mooredBoats(),
        berths.freeBerths());
  }
}
