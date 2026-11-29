package pt.ua.tqs.barkito.maintenance.models;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TicketNoteTest {

  private static final Instant NINE_FORTY = Instant.parse("2026-11-26T09:40:00Z");

  @Test
  void aNoteKeepsItsTextWithoutSurroundingSpaces() {
    UUID ticket = UUID.randomUUID();
    UUID technician = UUID.randomUUID();

    TicketNote note =
        TicketNote.write(ticket, technician, "  Cracked seal, needs the workshop ", NINE_FORTY);

    assertThat(note.ticketId()).isEqualTo(ticket);
    assertThat(note.technicianId()).isEqualTo(technician);
    assertThat(note.text()).isEqualTo("Cracked seal, needs the workshop");
    assertThat(note.createdAt()).isEqualTo(NINE_FORTY);
  }

  @Test
  void aNoteNeedsSomeText() {
    assertThatThrownBy(
            () -> TicketNote.write(UUID.randomUUID(), UUID.randomUUID(), "  ", NINE_FORTY))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
