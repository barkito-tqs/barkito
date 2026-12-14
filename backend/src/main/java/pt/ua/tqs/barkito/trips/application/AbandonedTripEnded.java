package pt.ua.tqs.barkito.trips.application;

import pt.ua.tqs.barkito.trips.port.TripEndedNotice;

/**
 * BR15: published inside the transaction that ends the abandoned trip; the end user is told after
 * it commits. The price was already settled in that transaction, so the listener only notifies.
 */
public record AbandonedTripEnded(String customerId, TripEndedNotice notice) {}
