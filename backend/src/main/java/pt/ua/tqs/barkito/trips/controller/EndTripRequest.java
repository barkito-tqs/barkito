package pt.ua.tqs.barkito.trips.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/**
 * The berth an end user chose to end their trip in (BR14), and the problem they report with the
 * boat, if any (US-38).
 */
public record EndTripRequest(@NotNull UUID berthId, @Valid ProblemRequest problem) {}
