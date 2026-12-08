package pt.ua.tqs.barkito.maintenance.models;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

@Requirement("BRK-59")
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

  @Test
  void aNoteHasAtMost1000Characters() {
    UUID ticket = UUID.randomUUID();
    UUID technician = UUID.randomUUID();

    assertThat(TicketNote.write(ticket, technician, "a".repeat(1000), NINE_FORTY).text())
        .hasSize(TicketNote.MAX_TEXT_LENGTH);
    assertThatThrownBy(() -> TicketNote.write(ticket, technician, "a".repeat(1001), NINE_FORTY))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("1001");
  }
}
