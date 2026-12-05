package pt.ua.tqs.barkito.trips.controller;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/** The berth an end user chose to end their trip in (BR14). */
public record EndTripRequest(@NotNull UUID berthId) {}
