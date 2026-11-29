package pt.ua.tqs.barkito.maintenance.controller;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import pt.ua.tqs.barkito.maintenance.models.TicketNote;

/** US-22: what the Field Technician did or found. */
public record AddNoteRequest(@NotBlank @Size(max = TicketNote.MAX_TEXT_LENGTH) String text) {}
