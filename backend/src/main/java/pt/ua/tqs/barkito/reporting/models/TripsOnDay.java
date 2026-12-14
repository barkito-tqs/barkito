package pt.ua.tqs.barkito.reporting.models;

import java.time.LocalDate;

/** How many trips started on a day (US-31). */
public record TripsOnDay(LocalDate day, int trips) {}
