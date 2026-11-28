package pt.ua.tqs.barkito.maintenance.adapter.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import pt.ua.tqs.barkito.maintenance.domain.TicketNote;

class InMemoryTicketNoteRepositoryTest {

  private static final UUID TICKET = UUID.randomUUID();
  private static final UUID TIAGO = UUID.randomUUID();

  private final InMemoryTicketNoteRepository notes = new InMemoryTicketNoteRepository();

  @Test
  void listsTheNotesOfATicketOldestFirst() {
    TicketNote later =
        notes.save(
            TicketNote.write(
                TICKET, TIAGO, "Seal replaced", Instant.parse("2026-11-26T11:00:00Z")));
    TicketNote sooner =
        notes.save(
            TicketNote.write(
                TICKET, TIAGO, "Water inside the hull", Instant.parse("2026-11-26T09:00:00Z")));
    notes.save(
        TicketNote.write(
            UUID.randomUUID(), TIAGO, "Other ticket", Instant.parse("2026-11-26T10:00:00Z")));

    assertThat(notes.findByTicketId(TICKET)).containsExactly(sooner, later);
  }
}
