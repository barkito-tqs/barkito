package pt.ua.tqs.barkito.maintenance.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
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
import pt.ua.tqs.barkito.maintenance.models.TicketStatus;
import pt.ua.tqs.barkito.maintenance.models.TicketType;

@DataJpaTest
@ImportTestcontainers(PostgresTestcontainer.class)
class TicketRepositoryIT {

  private static final Instant NOW = Instant.parse("2026-11-26T10:00:00Z");

  @Autowired private TicketRepository tickets;

  @Autowired private FieldTechnicianRepository technicians;

  @Autowired private BoatRepository boats;

  @Autowired private DockRepository docks;

  private Dock dock;
  private FieldTechnician tiago;
  private FieldTechnician rui;

  @BeforeEach
  void setUp() {
    dock = docks.saveAndFlush(TestDocks.uniqueDock("Dock"));
    tiago = aTechnician("Tiago");
    rui = aTechnician("Rui");
  }

  private FieldTechnician aTechnician(String name) {
    UUID id = UUID.randomUUID();
    return technicians.saveAndFlush(new FieldTechnician(id, "idp-" + id, name, Set.of()));
  }

  private Boat aBoat() {
    String code = "B-" + UUID.randomUUID().toString().substring(0, 6);
    return boats.saveAndFlush(Boat.register(code, BoatType.STANDARD, dock.id()));
  }

  private Ticket aTicket(
      Boat boat, TicketType type, TicketStatus status, UUID technicianId, long dueInMinutes) {
    return tickets.saveAndFlush(
        new Ticket(
            UUID.randomUUID(),
            boat.id(),
            type,
            status,
            technicianId,
            NOW,
            NOW.plusSeconds(dueInMinutes * 60),
            null,
            status == TicketStatus.CLOSED ? NOW : null));
  }

  @Test
  void findsEveryTicketOrderedByDeadline() {
    Boat boat = aBoat();
    Ticket late = aTicket(boat, TicketType.CHARGE, TicketStatus.OPEN, null, 90);
    Ticket early = aTicket(boat, TicketType.REPAIR, TicketStatus.OPEN, null, 10);
    Ticket closed = aTicket(boat, TicketType.TOW, TicketStatus.CLOSED, tiago.id(), 30);

    List<Ticket> mine =
        tickets.findAllByOrderByDueAtAsc().stream()
            .filter(t -> t.boatId().equals(boat.id()))
            .toList();

    assertThat(mine).containsExactly(early, closed, late);
  }

  @Test
  void findsTheOpenTicketsOfATechnicianOrderedByDeadline() {
    Boat boat = aBoat();
    Ticket late = aTicket(boat, TicketType.CHARGE, TicketStatus.OPEN, tiago.id(), 90);
    Ticket early = aTicket(boat, TicketType.REPAIR, TicketStatus.OPEN, tiago.id(), 10);
    aTicket(boat, TicketType.TOW, TicketStatus.CLOSED, tiago.id(), 5);
    aTicket(boat, TicketType.RETURN, TicketStatus.OPEN, rui.id(), 1);

    assertThat(tickets.findByStatusAndTechnicianIdOrderByDueAtAsc(TicketStatus.OPEN, tiago.id()))
        .containsExactly(early, late);
  }

  @Test
  void countsTheOpenTicketsOfATechnician() {
    Boat boat = aBoat();
    aTicket(boat, TicketType.CHARGE, TicketStatus.OPEN, tiago.id(), 90);
    aTicket(boat, TicketType.REPAIR, TicketStatus.OPEN, tiago.id(), 10);
    aTicket(boat, TicketType.TOW, TicketStatus.CLOSED, tiago.id(), 5);
    aTicket(boat, TicketType.RETURN, TicketStatus.OPEN, rui.id(), 1);

    assertThat(tickets.countByStatusAndTechnicianId(TicketStatus.OPEN, tiago.id())).isEqualTo(2);
    assertThat(tickets.countByStatusAndTechnicianId(TicketStatus.OPEN, rui.id())).isEqualTo(1);
    assertThat(tickets.countByStatusAndTechnicianId(TicketStatus.OPEN, UUID.randomUUID())).isZero();
  }

  @Test
  void findsTheOpenUnassignedTickets() {
    Boat boat = aBoat();
    Ticket late = aTicket(boat, TicketType.CHARGE, TicketStatus.OPEN, null, 90);
    Ticket early = aTicket(boat, TicketType.REPAIR, TicketStatus.OPEN, null, 10);
    Ticket assigned = aTicket(boat, TicketType.TOW, TicketStatus.OPEN, tiago.id(), 5);
    Ticket closed = aTicket(boat, TicketType.RETURN, TicketStatus.CLOSED, null, 1);

    List<Ticket> found =
        tickets.findByStatusAndTechnicianIdIsNullOrderByDueAtAsc(TicketStatus.OPEN);

    assertThat(found).contains(early, late).doesNotContain(assigned, closed);
    assertThat(found.indexOf(early)).isLessThan(found.indexOf(late));
  }

  @Test
  void tellsWhetherABoatHasAnOpenTicketOfAType() {
    Boat boat = aBoat();
    aTicket(boat, TicketType.REPAIR, TicketStatus.OPEN, null, 10);
    aTicket(boat, TicketType.CHARGE, TicketStatus.CLOSED, null, 10);

    assertThat(
            tickets.existsByBoatIdAndTypeAndStatus(boat.id(), TicketType.REPAIR, TicketStatus.OPEN))
        .isTrue();
    assertThat(
            tickets.existsByBoatIdAndTypeAndStatus(boat.id(), TicketType.CHARGE, TicketStatus.OPEN))
        .isFalse();
    assertThat(tickets.existsByBoatIdAndTypeAndStatus(boat.id(), TicketType.TOW, TicketStatus.OPEN))
        .isFalse();
    assertThat(
            tickets.existsByBoatIdAndTypeAndStatus(
                aBoat().id(), TicketType.REPAIR, TicketStatus.OPEN))
        .isFalse();
  }

  @Test
  void locksATicketById() {
    Ticket ticket = aTicket(aBoat(), TicketType.REPAIR, TicketStatus.OPEN, null, 10);

    assertThat(tickets.findLockedById(ticket.id())).contains(ticket);
    assertThat(tickets.findLockedById(UUID.randomUUID())).isEmpty();
  }

  @Test
  void findsATicketById() {
    Ticket ticket = aTicket(aBoat(), TicketType.TOW, TicketStatus.OPEN, tiago.id(), 10);

    assertThat(tickets.findById(ticket.id())).contains(ticket);
    assertThat(tickets.findById(UUID.randomUUID())).isEmpty();
  }
}
