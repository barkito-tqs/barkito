package pt.ua.tqs.barkito.fleet.controller;

import java.util.UUID;
import pt.ua.tqs.barkito.fleet.application.DockFreeBerths;
import pt.ua.tqs.barkito.fleet.models.Dock;

/** A dock and how many of its berths in service are free, for the end user (BR14). */
public record FreeBerthsResponse(
    UUID dockId, String name, double latitude, double longitude, long freeBerths) {

  static FreeBerthsResponse from(DockFreeBerths free) {
    Dock dock = free.dock();
    return new FreeBerthsResponse(
        dock.id(),
        dock.name(),
        dock.position().latitude(),
        dock.position().longitude(),
        free.freeBerths());
  }
}
