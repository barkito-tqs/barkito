package pt.ua.tqs.barkito.maintenance.domain;

import java.util.List;
import java.util.UUID;

/** Port to store the notes of tickets (US-22). */
public interface TicketNoteRepository {

  TicketNote save(TicketNote note);

  /** The notes of a ticket, oldest first. */
  List<TicketNote> findByTicketId(UUID ticketId);
}
