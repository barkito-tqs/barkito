package pt.ua.tqs.barkito.maintenance.controller;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/** US-39: the dock the technician is in charge of from now on. */
public record AssignDockRequest(@NotNull UUID dockId) {}
