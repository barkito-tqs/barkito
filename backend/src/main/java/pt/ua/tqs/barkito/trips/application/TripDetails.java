package pt.ua.tqs.barkito.trips.application;

import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.trips.models.Trip;

/** A trip with its boat, as the boat is now. */
public record TripDetails(Trip trip, Boat boat) {}
