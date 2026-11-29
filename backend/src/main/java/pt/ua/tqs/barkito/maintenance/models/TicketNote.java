package pt.ua.tqs.barkito.maintenance.models;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** What a Field Technician recorded on a ticket, for example why a repair needs the workshop. */
public record TicketNote(
    UUID id, UUID ticketId, UUID technicianId, String text, Instant createdAt) {

  /** A few sentences; longer reports belong outside the ticket. */
  public static final int MAX_TEXT_LENGTH = 1000;

  public TicketNote {
    Objects.requireNonNull(id);
    Objects.requireNonNull(ticketId);
    Objects.requireNonNull(technicianId);
    Objects.requireNonNull(text);
    Objects.requireNonNull(createdAt);
    if (text.isBlank()) {
      throw new IllegalArgumentException("A note needs some text");
    }
    if (text.length() > MAX_TEXT_LENGTH) {
      throw new IllegalArgumentException(
          "A note has at most " + MAX_TEXT_LENGTH + " characters, got " + text.length());
    }
  }

  /** A new note; surrounding spaces are removed. */
  public static TicketNote write(UUID ticketId, UUID technicianId, String text, Instant createdAt) {
    return new TicketNote(UUID.randomUUID(), ticketId, technicianId, text.strip(), createdAt);
  }
}
