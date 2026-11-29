package pt.ua.tqs.barkito.maintenance.application;

import java.util.List;
import java.util.Objects;
import pt.ua.tqs.barkito.maintenance.models.Ticket;
import pt.ua.tqs.barkito.maintenance.models.TicketNote;

/**
 * A ticket with the code of its boat, the name of its Field Technician (null when it has none) and
 * its notes, oldest first.
 */
public record TicketDetails(
    Ticket ticket, String boatCode, String technicianName, List<TicketNote> notes) {

  public TicketDetails {
    Objects.requireNonNull(ticket);
    notes = List.copyOf(notes);
  }
}
