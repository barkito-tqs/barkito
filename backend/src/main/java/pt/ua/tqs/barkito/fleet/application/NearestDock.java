package pt.ua.tqs.barkito.fleet.application;

import pt.ua.tqs.barkito.fleet.models.Dock;

/** A dock with free berths and how far it is from a position, in metres (BR14). */
public record NearestDock(Dock dock, long freeBerths, double distanceMetres) {}
