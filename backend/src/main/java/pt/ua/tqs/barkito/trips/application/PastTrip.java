package pt.ua.tqs.barkito.trips.application;

import pt.ua.tqs.barkito.trips.models.Trip;

/**
 * US-29: an ended trip as the end user's dashboard shows it, with the code of its boat and the
 * names of the docks it went from and to. {@code startDock} is null when the trip started before
 * the start dock was kept; {@code endDock} is null when the trip did not end in a berth.
 */
public record PastTrip(Trip trip, String boatCode, String startDock, String endDock) {}
