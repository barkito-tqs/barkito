package pt.ua.tqs.barkito.maintenance.controller;

import java.time.Instant;
import java.util.UUID;
import pt.ua.tqs.barkito.maintenance.models.TicketNote;

/** A note a Field Technician wrote on a ticket. */
public record TicketNoteResponse(UUID technicianId, String text, Instant createdAt) {

  static TicketNoteResponse from(TicketNote note) {
    return new TicketNoteResponse(note.technicianId(), note.text(), note.createdAt());
  }
}
