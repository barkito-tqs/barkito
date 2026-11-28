package pt.ua.tqs.barkito.maintenance.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** What a Field Technician recorded on a ticket, for example why a repair needs the workshop. */
public record TicketNote(
    UUID id, UUID ticketId, UUID technicianId, String text, Instant createdAt) {

  public TicketNote {
    Objects.requireNonNull(id);
    Objects.requireNonNull(ticketId);
    Objects.requireNonNull(technicianId);
    Objects.requireNonNull(text);
    Objects.requireNonNull(createdAt);
    if (text.isBlank()) {
      throw new IllegalArgumentException("A note needs some text");
    }
  }

  /** A new note; surrounding spaces are removed. */
  public static TicketNote write(UUID ticketId, UUID technicianId, String text, Instant createdAt) {
    return new TicketNote(UUID.randomUUID(), ticketId, technicianId, text.strip(), createdAt);
  }
}
