package pt.ua.tqs.barkito.maintenance.repository;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.testcontainers.context.ImportTestcontainers;
import pt.ua.tqs.barkito.PostgresTestcontainer;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.models.Dock;
import pt.ua.tqs.barkito.fleet.models.TestDocks;
import pt.ua.tqs.barkito.fleet.repository.BoatRepository;
import pt.ua.tqs.barkito.fleet.repository.DockRepository;
import pt.ua.tqs.barkito.maintenance.models.FieldTechnician;
import pt.ua.tqs.barkito.maintenance.models.Ticket;
import pt.ua.tqs.barkito.maintenance.models.TicketNote;
import pt.ua.tqs.barkito.maintenance.models.TicketStatus;
import pt.ua.tqs.barkito.maintenance.models.TicketType;

@DataJpaTest
@ImportTestcontainers(PostgresTestcontainer.class)
@Requirement("BRK-59")
class TicketNoteRepositoryIT {

  private static final Instant NOW = Instant.parse("2026-11-26T10:00:00Z");

  @Autowired private TicketNoteRepository notes;

  @Autowired private TicketRepository tickets;

  @Autowired private FieldTechnicianRepository technicians;

  @Autowired private BoatRepository boats;

  @Autowired private DockRepository docks;

  private FieldTechnician technician;

  private Ticket aTicket() {
    Dock dock = docks.saveAndFlush(TestDocks.uniqueDock("Dock"));
    Boat boat =
        boats.saveAndFlush(
            Boat.register(
                "B-" + UUID.randomUUID().toString().substring(0, 6), BoatType.STANDARD, dock.id()));
    if (technician == null) {
      UUID id = UUID.randomUUID();
      technician =
          technicians.saveAndFlush(
              new FieldTechnician(
                  id, "idp-" + id, "Tiago", docks.saveAndFlush(TestDocks.uniqueDock("Desk")).id()));
    }
    return tickets.saveAndFlush(
        new Ticket(
            UUID.randomUUID(),
            boat.id(),
            TicketType.REPAIR,
            TicketStatus.OPEN,
            technician.id(),
            NOW,
            NOW.plusSeconds(3600),
            null,
            null));
  }

  @Test
  void findsTheNotesOfATicketOldestFirst() {
    Ticket ticket = aTicket();
    Ticket other = aTicket();
    TicketNote second =
        notes.saveAndFlush(
            TicketNote.write(ticket.id(), technician.id(), "Second", NOW.plusSeconds(60)));
    TicketNote first =
        notes.saveAndFlush(TicketNote.write(ticket.id(), technician.id(), "First", NOW));
    notes.saveAndFlush(TicketNote.write(other.id(), technician.id(), "Elsewhere", NOW));

    assertThat(notes.findByTicketIdOrderByCreatedAtAsc(ticket.id())).containsExactly(first, second);
    assertThat(notes.findByTicketIdOrderByCreatedAtAsc(UUID.randomUUID())).isEmpty();
  }
}
