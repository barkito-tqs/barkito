package pt.ua.tqs.barkito.maintenance.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.context.ImportTestcontainers;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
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
import pt.ua.tqs.barkito.maintenance.models.MaintenanceRules;
import pt.ua.tqs.barkito.maintenance.models.SlaPolicy;
import pt.ua.tqs.barkito.maintenance.models.Ticket;
import pt.ua.tqs.barkito.maintenance.models.TicketActionRefusedException;
import pt.ua.tqs.barkito.maintenance.models.TicketStatus;
import pt.ua.tqs.barkito.maintenance.models.TicketType;
import pt.ua.tqs.barkito.maintenance.repository.FieldTechnicianRepository;
import pt.ua.tqs.barkito.maintenance.repository.TicketRepository;
import pt.ua.tqs.barkito.rules.models.OperatingHours;

/**
 * Tickets and the boat changes that open and close them, against PostgreSQL. The tests store their
 * own dock, boats and technician under unique names and remove them afterwards: the database is
 * shared with every other test, and these commit.
 */
@SpringBootTest
@ImportTestcontainers(PostgresTestcontainer.class)
@Requirement("BRK-59")
class TicketServiceIT {

  private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");

  private static final int ROUNDS = 20;

  private static final long BLOCKED_FOR_MILLIS = 300;

  @Autowired private TicketService service;

  @Autowired private BoatService boatService;

  @Autowired private DockRepository docks;

  @Autowired private BerthRepository berths;

  @Autowired private BoatRepository boats;

  @Autowired private FieldTechnicianRepository technicians;

  @Autowired private TicketRepository tickets;

  @Autowired private JdbcTemplate jdbc;

  @Autowired private PlatformTransactionManager transactionManager;

  @Autowired private MaintenanceRules rules;

  private Dock dock;
  private FieldTechnician technician;
  private final List<UUID> boatIds = new ArrayList<>();

  @BeforeEach
  void setUp() {
    dock = docks.saveAndFlush(TestDocks.uniqueDock("Maintenance"));
    UUID id = UUID.randomUUID();
    technician = technicians.saveAndFlush(new FieldTechnician(id, "idp-" + id, "Tiago", dock.id()));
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
  @Requirement("BRK-58")
  void aBoatChangeAndItsTicketCommitTogether() {
    BoatStatus fine = new BoatStatus(80, dock.id(), null, true, true, List.of());
    Boat boat = aBoat(BoatState.AVAILABLE, fine);

    boatService.recordStatus(
        boat.code(), new BoatStatus(80, dock.id(), null, true, true, List.of("MOTOR_OVERHEAT")));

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

  /**
   * BR17: a new ticket counts its technician's open tickets only after the tickets being given to
   * them meanwhile are stored. Another transaction holds the technician and gives them tickets up
   * to the maximum; the boat change waits, then sees the technician is full and picks someone else.
   */
  @Test
  @Requirement("BRK-58")
  void aTicketWaitsForTheTechnicianBeforeCountingTheirOpenTickets() throws Exception {
    int maximum = rules.maxOpenTicketsPerTechnician();
    List<Boat> alreadyWaiting = new ArrayList<>();
    for (int i = 0; i < maximum; i++) {
      alreadyWaiting.add(aBoat(BoatState.REPAIR_REQUIRED, null));
    }
    BoatStatus fine = new BoatStatus(80, dock.id(), null, true, true, List.of());
    Boat boat = aBoat(BoatState.AVAILABLE, fine);
    BoatStatus faulty = new BoatStatus(80, dock.id(), null, true, true, List.of("MOTOR_OVERHEAT"));
    ExecutorService thread = Executors.newSingleThreadExecutor();
    try {
      Future<?> change =
          new TransactionTemplate(transactionManager)
              .execute(
                  status -> {
                    jdbc.queryForObject(
                        "select id from field_technician where id = ? for update",
                        UUID.class,
                        technician.id());
                    alreadyWaiting.forEach(this::insertOpenTicketForTheTechnician);
                    Future<?> running =
                        thread.submit(() -> boatService.recordStatus(boat.code(), faulty));
                    pause();
                    assertThat(running).as("the boat change waits for the technician").isNotDone();
                    return running;
                  });
      change.get(5, TimeUnit.SECONDS);
    } finally {
      thread.shutdown();
    }

    assertThat(tickets.countByStatusAndTechnicianId(TicketStatus.OPEN, technician.id()))
        .isEqualTo(maximum);
    assertThat(tickets.findAll().stream().filter(t -> t.boatId().equals(boat.id())))
        .singleElement()
        .satisfies(ticket -> assertThat(ticket.technicianId()).isNotEqualTo(technician.id()));
  }

  private void insertOpenTicketForTheTechnician(Boat boat) {
    Instant now = Instant.now();
    jdbc.update(
        "insert into ticket (id, boat_id, technician_id, type, status, opened_at, due_at)"
            + " values (?, ?, ?, 'REPAIR', 'OPEN', ?, ?)",
        UUID.randomUUID(),
        boat.id(),
        technician.id(),
        Timestamp.from(now),
        Timestamp.from(now.plus(Duration.ofDays(1))));
  }

  private static void pause() {
    try {
      Thread.sleep(BLOCKED_FOR_MILLIS);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }

  @Test
  void aNoteWaitsForTheLockOfItsTicket() throws Exception {
    UUID ticketId = aChargeTicket();

    Future<?> note = whileHoldingTheLockOf(ticketId, () -> addNote(ticketId), null);

    note.get(5, TimeUnit.SECONDS);
    assertThat(noteCount(ticketId)).isEqualTo(1);
  }

  @Test
  void aClosingWaitsForTheLockOfItsTicket() throws Exception {
    UUID ticketId = aChargeTicket();

    Future<?> close =
        whileHoldingTheLockOf(
            ticketId, () -> service.close(technician.idpSubject(), ticketId), null);

    close.get(5, TimeUnit.SECONDS);
    assertThat(tickets.findById(ticketId).orElseThrow().status()).isEqualTo(TicketStatus.CLOSED);
  }

  @Test
  void aNoteWaitingForTheLockIsRefusedWhenTheTicketClosedMeanwhile() throws Exception {
    UUID ticketId = aChargeTicket();

    Future<?> note =
        whileHoldingTheLockOf(
            ticketId,
            () -> addNote(ticketId),
            () ->
                jdbc.update(
                    "update ticket set status = 'CLOSED', closed_at = now() where id = ?",
                    ticketId));

    assertThatThrownBy(() -> note.get(5, TimeUnit.SECONDS))
        .hasCauseInstanceOf(TicketActionRefusedException.class);
    assertThat(noteCount(ticketId)).isZero();
  }

  @Test
  void aNoteOnAClosedTicketIsRefused() {
    UUID ticketId = aChargeTicket();
    service.close(technician.idpSubject(), ticketId);

    assertThatThrownBy(() -> addNote(ticketId)).isInstanceOf(TicketActionRefusedException.class);
    assertThat(noteCount(ticketId)).isZero();
  }

  /**
   * Locks the ticket row in a transaction of its own, runs {@code whileLocked} (if any) in it, and
   * starts the action in another thread. The action must still be blocked after a pause; it is
   * returned once the lock is released.
   */
  private Future<?> whileHoldingTheLockOf(UUID ticketId, Runnable action, Runnable whileLocked)
      throws Exception {
    ExecutorService thread = Executors.newSingleThreadExecutor();
    try {
      return new TransactionTemplate(transactionManager)
          .execute(
              status -> {
                jdbc.queryForObject(
                    "select id from ticket where id = ? for update", UUID.class, ticketId);
                if (whileLocked != null) {
                  whileLocked.run();
                }
                Future<?> running = thread.submit(action);
                try {
                  Thread.sleep(BLOCKED_FOR_MILLIS);
                } catch (InterruptedException e) {
                  Thread.currentThread().interrupt();
                }
                assertThat(running).as("the action waits for the lock").isNotDone();
                return running;
              });
    } finally {
      thread.shutdown();
    }
  }

  private int noteCount(UUID ticketId) {
    return jdbc.queryForObject(
        "select count(*) from ticket_note where ticket_id = ?", Integer.class, ticketId);
  }

  /** A smoke test of the two together; the tests above prove the lock itself. */
  @Test
  void aNoteAndACloseRacingOnOneTicketNeverLeaveALateNote() throws Exception {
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
            BoatState.CHARGE_REQUIRED, new BoatStatus(10, dock.id(), null, true, true, List.of()));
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

  /**
   * US-25: the arrival on site is stored, and the towed boat is moored in its berth and returns to
   * service together with the closing of its ticket.
   */
  @Test
  @Requirement("BRK-67")
  void aTowedBoatIsMooredAndItsTicketClosedTogether() {
    Berth berth = berths.saveAndFlush(Berth.create(dock.id(), 1));
    BoatStatus towedIn = new BoatStatus(10, dock.id(), null, true, true, List.of());
    Boat boat = aBoat(BoatState.TOW_REQUIRED, towedIn);
    Ticket tow =
        tickets.saveAndFlush(
            Ticket.open(
                boat.id(),
                TicketType.TOW,
                technician.id(),
                Instant.now(),
                SlaPolicy.DEFAULTS.get(TicketType.TOW),
                OperatingHours.DEFAULT,
                LISBON));

    service.recordArrival(technician.idpSubject(), tow.id());
    service.close(technician.idpSubject(), tow.id(), berth.id());

    Boat moored = boats.findById(boat.id()).orElseThrow();
    assertThat(moored.state()).isEqualTo(BoatState.CHARGING);
    assertThat(moored.berthId()).contains(berth.id());
    Ticket closed = tickets.findById(tow.id()).orElseThrow();
    assertThat(closed.status()).isEqualTo(TicketStatus.CLOSED);
    assertThat(closed.arrivedAt()).isNotNull();
  }
}
