package pt.ua.tqs.barkito.maintenance.controller;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/** US-23: the Field Technician who takes the ticket from now on. */
public record ReassignTicketRequest(@NotNull UUID technicianId) {}
