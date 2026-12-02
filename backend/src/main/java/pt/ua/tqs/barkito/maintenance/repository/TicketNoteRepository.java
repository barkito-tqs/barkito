package pt.ua.tqs.barkito.maintenance.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import pt.ua.tqs.barkito.maintenance.models.TicketNote;

public interface TicketNoteRepository extends JpaRepository<TicketNote, UUID> {

  /** The notes of a ticket, oldest first. */
  List<TicketNote> findByTicketIdOrderByCreatedAtAsc(UUID ticketId);
}
