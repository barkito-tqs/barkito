package pt.ua.tqs.barkito.maintenance.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.testcontainers.context.ImportTestcontainers;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import pt.ua.tqs.barkito.PostgresTestcontainer;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.models.Dock;
import pt.ua.tqs.barkito.fleet.models.ProblemCategory;
import pt.ua.tqs.barkito.fleet.models.TestDocks;
import pt.ua.tqs.barkito.fleet.repository.BoatRepository;
import pt.ua.tqs.barkito.fleet.repository.DockRepository;
import pt.ua.tqs.barkito.maintenance.models.FieldTechnician;
import pt.ua.tqs.barkito.maintenance.models.ReportedProblem;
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

  @Autowired private PlatformTransactionManager transactionManager;

  @Autowired private DataSource dataSource;

  @Autowired private JdbcTemplate jdbc;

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
    UUID assignedDock = docks.saveAndFlush(TestDocks.uniqueDock("Desk")).id();
    return technicians.saveAndFlush(new FieldTechnician(id, "idp-" + id, name, assignedDock));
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
  @Requirement("BRK-58")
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
  @Requirement("BRK-59")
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
  @Requirement("BRK-58")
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
  @Requirement("BRK-62")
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
  @Requirement("BRK-66")
  void findsTheOpenTicketsPastTheirDeadlineThatAreNotMarkedOverdueYet() {
    Boat boat = aBoat();
    Ticket breached = aTicket(boat, TicketType.CHARGE, TicketStatus.OPEN, tiago.id(), -1);
    Ticket dueNow = aTicket(boat, TicketType.REPAIR, TicketStatus.OPEN, tiago.id(), 0);
    Ticket closed = aTicket(boat, TicketType.TOW, TicketStatus.CLOSED, tiago.id(), -1);
    Ticket marked = aTicket(boat, TicketType.RETURN, TicketStatus.OPEN, tiago.id(), -1);
    marked.markOverdueAt(NOW);
    tickets.saveAndFlush(marked);

    List<Ticket> found =
        tickets.findByStatusAndOverdueAtIsNullAndDueAtBefore(TicketStatus.OPEN, NOW);

    assertThat(found).contains(breached).doesNotContain(dueNow, closed, marked);
  }

  /** US-06: the open tickets of a retired boat, and only those, are closed. */
  @Test
  @Requirement("BRK-58")
  void findsTheOpenTicketsOfOneBoat() {
    Boat boat = aBoat();
    Ticket repair = aTicket(boat, TicketType.REPAIR, TicketStatus.OPEN, tiago.id(), 10);
    Ticket tow = aTicket(boat, TicketType.TOW, TicketStatus.OPEN, null, 30);
    Ticket closed = aTicket(boat, TicketType.CHARGE, TicketStatus.CLOSED, tiago.id(), 5);
    Ticket otherBoat = aTicket(aBoat(), TicketType.REPAIR, TicketStatus.OPEN, rui.id(), 10);

    List<Ticket> found = tickets.findLockedByBoatIdAndStatus(boat.id(), TicketStatus.OPEN);

    assertThat(found).containsExactlyInAnyOrder(repair, tow).doesNotContain(closed, otherBoat);
  }

  @Test
  @Requirement("BRK-58")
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
  void findsALockedTicketByIdAndNothingForAnUnknownId() {
    Ticket ticket = aTicket(aBoat(), TicketType.REPAIR, TicketStatus.OPEN, null, 10);

    assertThat(tickets.findLockedById(ticket.id())).contains(ticket);
    assertThat(tickets.findLockedById(UUID.randomUUID())).isEmpty();
  }

  /** Committed rows and two real connections: the lock of one shows in the other. */
  @Test
  @Transactional(propagation = NOT_SUPPORTED)
  void findLockedByIdHoldsTheRowLockUntilTheTransactionEnds() throws Exception {
    TransactionTemplate transaction = new TransactionTemplate(transactionManager);
    Dock lockDock = transaction.execute(status -> docks.saveAndFlush(TestDocks.uniqueDock("Lock")));
    Boat boat =
        transaction.execute(
            status ->
                boats.saveAndFlush(
                    Boat.register(
                        "B-" + UUID.randomUUID().toString().substring(0, 6),
                        BoatType.STANDARD,
                        lockDock.id())));
    Ticket ticket =
        transaction.execute(
            status ->
                tickets.saveAndFlush(
                    new Ticket(
                        UUID.randomUUID(),
                        boat.id(),
                        TicketType.REPAIR,
                        TicketStatus.OPEN,
                        null,
                        NOW,
                        NOW.plusSeconds(600),
                        null,
                        null)));
    try {
      transaction.executeWithoutResult(
          status -> {
            tickets.findLockedById(ticket.id()).orElseThrow();

            assertThatThrownBy(() -> lockNowait(ticket.id()))
                .isInstanceOf(SQLException.class)
                .extracting(e -> ((SQLException) e).getSQLState())
                .isEqualTo("55P03");
          });

      assertThatCode(() -> lockNowait(ticket.id())).doesNotThrowAnyException();
    } finally {
      jdbc.update("delete from ticket where id = ?", ticket.id());
      jdbc.update("delete from boat where id = ?", boat.id());
      jdbc.update("delete from dock where id = ?", lockDock.id());
    }
  }

  /** Tries to lock the row from another connection, failing at once if it is locked. */
  private void lockNowait(UUID ticketId) throws SQLException {
    try (Connection other = dataSource.getConnection();
        PreparedStatement select =
            other.prepareStatement("select id from ticket where id = ? for update nowait")) {
      select.setObject(1, ticketId);
      select.executeQuery();
    }
  }

  @Test
  @Requirement("BRK-58")
  void findsATicketById() {
    Ticket ticket = aTicket(aBoat(), TicketType.TOW, TicketStatus.OPEN, tiago.id(), 10);

    assertThat(tickets.findById(ticket.id())).contains(ticket);
    assertThat(tickets.findById(UUID.randomUUID())).isEmpty();
  }

  @Requirement("BRK-61")
  @Test
  void storesTheReportedProblemAndFindsTheOpenRepairTicketOfABoat() {
    Boat boat = aBoat();
    Ticket repair = aTicket(boat, TicketType.REPAIR, TicketStatus.OPEN, null, 60);
    aTicket(boat, TicketType.REPAIR, TicketStatus.CLOSED, null, 60);
    repair.reportProblem(ProblemCategory.BATTERY, "Drains fast");
    tickets.saveAndFlush(repair);

    Ticket found =
        tickets
            .findByBoatIdAndTypeAndStatus(boat.id(), TicketType.REPAIR, TicketStatus.OPEN)
            .orElseThrow();

    assertThat(found.id()).isEqualTo(repair.id());
    assertThat(found.reportedProblem())
        .contains(new ReportedProblem(ProblemCategory.BATTERY, "Drains fast"));
  }
}
