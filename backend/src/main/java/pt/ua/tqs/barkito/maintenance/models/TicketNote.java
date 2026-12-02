package pt.ua.tqs.barkito.maintenance.models;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** What a Field Technician recorded on a ticket, for example why a repair needs the workshop. */
@Entity
@Table(name = "ticket_note")
public class TicketNote {

  /** A few sentences; longer reports belong outside the ticket. */
  public static final int MAX_TEXT_LENGTH = 1000;

  @Id private UUID id;

  @Column(name = "ticket_id", nullable = false)
  private UUID ticketId;

  @Column(name = "technician_id", nullable = false)
  private UUID technicianId;

  @Column(nullable = false, length = MAX_TEXT_LENGTH)
  private String text;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  protected TicketNote() {}

  public TicketNote(UUID id, UUID ticketId, UUID technicianId, String text, Instant createdAt) {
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
    this.id = id;
    this.ticketId = ticketId;
    this.technicianId = technicianId;
    this.text = text;
    this.createdAt = createdAt;
  }

  /** A new note; surrounding spaces are removed. */
  public static TicketNote write(UUID ticketId, UUID technicianId, String text, Instant createdAt) {
    return new TicketNote(UUID.randomUUID(), ticketId, technicianId, text.strip(), createdAt);
  }

  public UUID id() {
    return id;
  }

  public UUID ticketId() {
    return ticketId;
  }

  public UUID technicianId() {
    return technicianId;
  }

  public String text() {
    return text;
  }

  public Instant createdAt() {
    return createdAt;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof TicketNote note && id.equals(note.id);
  }

  @Override
  public int hashCode() {
    return id.hashCode();
  }
}
