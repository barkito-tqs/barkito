package pt.ua.tqs.barkito.maintenance.application;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import pt.ua.tqs.barkito.maintenance.models.Ticket;
import pt.ua.tqs.barkito.maintenance.models.TicketNote;

/**
 * A ticket with the code of its boat, the name of its Field Technician (null when it has none), its
 * notes, oldest first, and the dock its boat reports being at (null when on the canal or unknown),
 * where a towed or brought back boat is moored (US-25).
 */
public record TicketDetails(
    Ticket ticket,
    String boatCode,
    String technicianName,
    List<TicketNote> notes,
    UUID boatDockId) {

  public TicketDetails {
    Objects.requireNonNull(ticket);
    notes = List.copyOf(notes);
  }

  /** The details of a ticket whose boat is not known to be at a dock. */
  public TicketDetails(
      Ticket ticket, String boatCode, String technicianName, List<TicketNote> notes) {
    this(ticket, boatCode, technicianName, notes, null);
  }
}
