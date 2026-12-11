package pt.ua.tqs.barkito.trips.application;

import pt.ua.tqs.barkito.trips.port.TripEndedNotice;

/** BR16: published inside the reading's transaction; the end user is told after it commits. */
public record TripEndedOnTheCanal(String customerId, TripEndedNotice notice) {}
