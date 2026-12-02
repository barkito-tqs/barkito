package pt.ua.tqs.barkito.fleet.application;

import pt.ua.tqs.barkito.fleet.models.Dock;

/** A dock and how many of its berths in service are free (BR14). */
public record DockFreeBerths(Dock dock, long freeBerths) {}
