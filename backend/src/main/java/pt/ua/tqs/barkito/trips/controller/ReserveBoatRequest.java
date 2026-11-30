package pt.ua.tqs.barkito.trips.controller;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/** The boat an end user wants to reserve. */
public record ReserveBoatRequest(@NotNull UUID boatId) {}
