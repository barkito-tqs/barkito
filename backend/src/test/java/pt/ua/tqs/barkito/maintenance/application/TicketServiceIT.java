package pt.ua.tqs.barkito.maintenance.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.context.ImportTestcontainers;
import org.springframework.jdbc.core.JdbcTemplate;
import pt.ua.tqs.barkito.PostgresTestcontainer;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.models.Berth;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.models.Dock;
import pt.ua.tqs.barkito.fleet.models.TestDocks;
import pt.ua.tqs.barkito.fleet.repository.BerthRepository;
import pt.ua.tqs.barkito.fleet.repository.BoatRepository;
import pt.ua.tqs.barkito.fleet.repository.DockRepository;
import pt.ua.tqs.barkito.maintenance.models.FieldTechnician;
import pt.ua.tqs.barkito.maintenance.models.Ticket;
import pt.ua.tqs.barkito.maintenance.models.TicketActionRefusedException;
import pt.ua.tqs.barkito.maintenance.models.TicketStatus;
import pt.ua.tqs.barkito.maintenance.models.TicketType;
import pt.ua.tqs.barkito.maintenance.repository.FieldTechnicianRepository;
import pt.ua.tqs.barkito.maintenance.repository.TicketRepository;

/**
 * Tickets and the boat changes that open and close them, against PostgreSQL. The tests store their
 * own dock, boats and technician under unique names and remove them afterwards: the database is
 * shared with every other test, and these commit.
 */
@SpringBootTest
@ImportTestcontainers(PostgresTestcontainer.class)
class TicketServiceIT {

  private static final int ROUNDS = 20;

  @Autowired private TicketService service;

  @Autowired private BoatService boatService;

  @Autowired private DockRepository docks;

  @Autowired private BerthRepository berths;

  @Autowired private BoatRepository boats;

  @Autowired private FieldTechnicianRepository technicians;

  @Autowired private TicketRepository tickets;

  @Autowired private JdbcTemplate jdbc;

  private Dock dock;
  private Berth berth;
  private FieldTechnician technician;
  private final List<UUID> boatIds = new ArrayList<>();

  @BeforeEach
  void setUp() {
    dock = docks.saveAndFlush(TestDocks.uniqueDock("Maintenance"));
    berth = berths.saveAndFlush(Berth.create(dock.id(), 1));
    UUID id = UUID.randomUUID();
    technician =
        technicians.saveAndFlush(new FieldTechnician(id, "idp-" + id, "Tiago", Set.of(dock.id())));
  }

  @AfterEach
  void tearDown() {
    for (UUID boatId : boatIds) {
      jdbc.update(
          "delete from ticket_note where ticket_id in (select id from ticket where boat_id = ?)",
          boatId);
      jdbc.update("delete from ticket where boat_id = ?", boatId);
      jdbc.update("delete from boat where id = ?", boatId);
    }
    jdbc.update("delete from technician_dock where technician_id = ?", technician.id());
    jdbc.update("delete from field_technician where id = ?", technician.id());
    jdbc.update("delete from berth where dock_id = ?", dock.id());
    jdbc.update("delete from dock where id = ?", dock.id());
  }

  private Boat aBoat(BoatState state, BoatStatus status) {
    String code = "B-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase(Locale.ROOT);
    Boat boat =
        boats.saveAndFlush(
            Boat.restore(UUID.randomUUID(), code, BoatType.STANDARD, dock.id(), state, status));
    boatIds.add(boat.id());
    return boat;
  }

  @Test
  void aBoatChangeAndItsTicketCommitTogether() {
    BoatStatus fine = new BoatStatus(80, berth.id(), null, true, true, List.of());
    Boat boat = aBoat(BoatState.AVAILABLE, fine);

    boatService.recordStatus(
        boat.code(), new BoatStatus(80, berth.id(), null, true, true, List.of("MOTOR_OVERHEAT")));

    assertThat(boats.findById(boat.id()).orElseThrow().state())
        .isEqualTo(BoatState.REPAIR_REQUIRED);
    List<Ticket> forBoat =
        tickets.findAll().stream().filter(t -> t.boatId().equals(boat.id())).toList();
    assertThat(forBoat)
        .singleElement()
        .satisfies(
            ticket -> {
              assertThat(ticket.type()).isEqualTo(TicketType.REPAIR);
              assertThat(ticket.status()).isEqualTo(TicketStatus.OPEN);
              assertThat(ticket.technicianId()).isEqualTo(technician.id());
            });
  }

  @Test
  void aNoteAndACloseOnOneTicketDoNotInterleave() throws Exception {
    ExecutorService threads = Executors.newFixedThreadPool(2);
    try {
      for (int round = 0; round < ROUNDS; round++) {
        UUID ticketId = aChargeTicket();
        CountDownLatch start = new CountDownLatch(1);
        Future<?> note = threads.submit(() -> concurrently(start, () -> addNote(ticketId)));
        Future<?> close =
            threads.submit(
                () -> concurrently(start, () -> service.close(technician.idpSubject(), ticketId)));
        start.countDown();
        note.get();
        close.get();
      }
    } finally {
      threads.shutdownNow();
    }

    Integer lateNotes =
        jdbc.queryForObject(
            """
            select count(*) from ticket_note n join ticket t on t.id = n.ticket_id
            where t.boat_id::text = any (?) and n.created_at > t.closed_at
            """,
            Integer.class,
            (Object) boatIds.stream().map(UUID::toString).toArray(String[]::new));
    Integer stillOpen =
        jdbc.queryForObject(
            "select count(*) from ticket where boat_id::text = any (?) and status = 'OPEN'",
            Integer.class,
            (Object) boatIds.stream().map(UUID::toString).toArray(String[]::new));
    assertThat(lateNotes).isZero();
    assertThat(stillOpen).isZero();
  }

  private UUID aChargeTicket() {
    Boat boat =
        aBoat(
            BoatState.CHARGE_REQUIRED, new BoatStatus(10, berth.id(), null, true, true, List.of()));
    Instant now = Instant.now();
    return tickets
        .saveAndFlush(
            new Ticket(
                UUID.randomUUID(),
                boat.id(),
                TicketType.CHARGE,
                TicketStatus.OPEN,
                technician.id(),
                now,
                now.plusSeconds(7200),
                null,
                null))
        .id();
  }

  private void addNote(UUID ticketId) {
    service.addNote(technician.idpSubject(), ticketId, "On my way");
  }

  /** Runs the action once the start signal is given; a refusal after the closing is expected. */
  private static void concurrently(CountDownLatch start, Runnable action) {
    try {
      start.await();
      action.run();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    } catch (TicketActionRefusedException e) {
      // the other thread closed the ticket first: its note is refused, which is the point
    }
  }
}
