package pt.ua.tqs.barkito.maintenance.repository;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Repository;
import pt.ua.tqs.barkito.maintenance.models.TicketNote;

@Repository
public class InMemoryTicketNoteRepository implements TicketNoteRepository {

  private final Map<UUID, TicketNote> notes = new ConcurrentHashMap<>();

  @Override
  public TicketNote save(TicketNote note) {
    notes.put(note.id(), note);
    return note;
  }

  @Override
  public List<TicketNote> findByTicketId(UUID ticketId) {
    return notes.values().stream()
        .filter(note -> note.ticketId().equals(ticketId))
        .sorted(Comparator.comparing(TicketNote::createdAt))
        .toList();
  }
}
