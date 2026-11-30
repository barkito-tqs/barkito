package pt.ua.tqs.barkito.maintenance.repository;

import java.util.List;
import java.util.UUID;
import pt.ua.tqs.barkito.maintenance.models.TicketNote;

/** Stores the notes of tickets (US-22). */
public interface TicketNoteRepository {

  TicketNote save(TicketNote note);

  /** The notes of a ticket, oldest first. */
  List<TicketNote> findByTicketId(UUID ticketId);
}
