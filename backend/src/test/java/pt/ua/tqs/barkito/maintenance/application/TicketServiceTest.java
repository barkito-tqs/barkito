package pt.ua.tqs.barkito.maintenance.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.application.DockDetails;
import pt.ua.tqs.barkito.fleet.application.DockService;
import pt.ua.tqs.barkito.fleet.models.Berth;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatProblemReported;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStateChanged;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.models.Dock;
import pt.ua.tqs.barkito.fleet.models.Position;
import pt.ua.tqs.barkito.fleet.models.ProblemCategory;
import pt.ua.tqs.barkito.fleet.repository.BerthRepository;
import pt.ua.tqs.barkito.fleet.repository.BoatRepository;
import pt.ua.tqs.barkito.fleet.repository.DockRepository;
import pt.ua.tqs.barkito.maintenance.models.FieldTechnician;
import pt.ua.tqs.barkito.maintenance.models.MaintenanceRules;
import pt.ua.tqs.barkito.maintenance.models.ReportedProblem;
import pt.ua.tqs.barkito.maintenance.models.SlaPolicy;
import pt.ua.tqs.barkito.maintenance.models.Ticket;
import pt.ua.tqs.barkito.maintenance.models.TicketStatus;
import pt.ua.tqs.barkito.maintenance.models.TicketType;
import pt.ua.tqs.barkito.maintenance.repository.FieldTechnicianRepository;
import pt.ua.tqs.barkito.maintenance.repository.TicketNoteRepository;
import pt.ua.tqs.barkito.maintenance.repository.TicketRepository;
import pt.ua.tqs.barkito.rules.application.RulesService;
import pt.ua.tqs.barkito.rules.models.RulesOfUse;

/** US-21: a ticket is opened, assigned (BR17) and given a deadline (BR18) when a boat needs one. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@Requirement("BRK-58")
class TicketServiceTest {

  private static final ZoneId ZONE = ZoneId.of("Europe/Lisbon");
  private static final Instant TEN_AM = Instant.parse("2026-11-26T10:00:00Z");

  private static final Dock OLD_MARKET =
      new Dock(
          UUID.randomUUID(),
          "Old Market",
          null,
          new Position(40.641817, -8.66465),
          Dock.MAX_BERTHS);
  private static final Dock UNIVERSITY =
      new Dock(
          UUID.randomUUID(), "University", null, new Position(40.643923, -8.6412), Dock.MAX_BERTHS);
  private static final Berth MARKET_BERTH = Berth.create(OLD_MARKET.id(), 1);

  private static final FieldTechnician TIAGO =
      new FieldTechnician(
          UUID.randomUUID(), "idp-tiago-ferreira", "Tiago Ferreira", OLD_MARKET.id());
  private static final FieldTechnician RUI =
      new FieldTechnician(UUID.randomUUID(), "idp-rui-matos", "Rui Matos", UNIVERSITY.id());

  @Mock private TicketRepository tickets;

  @Mock private TicketNoteRepository notes;

  @Mock private FieldTechnicianRepository technicians;

  @Mock private DockService docks;

  @Mock private BoatService boats;

  @Mock private RulesService rulesOfUse;

  @Mock private SlaService slaDeadlines;

  private TicketService service;

  @BeforeEach
  void setUp() {
    when(rulesOfUse.current()).thenReturn(RulesOfUse.DEFAULT);
    when(slaDeadlines.policyFor(any(TicketType.class)))
        .thenAnswer(call -> SlaPolicy.DEFAULTS.get(call.<TicketType>getArgument(0)));
    service = serviceWith(MaintenanceRules.DEFAULT);
    when(docks.findAll())
        .thenReturn(
            List.of(
                new DockDetails(OLD_MARKET, List.of(MARKET_BERTH)),
                new DockDetails(UNIVERSITY, List.of())));
    when(technicians.findAllByOrderByNameAsc()).thenReturn(List.of(RUI, TIAGO));
    when(technicians.findAllLockedForAssignment()).thenReturn(List.of(RUI, TIAGO));
    when(tickets.save(any(Ticket.class))).thenAnswer(call -> call.getArgument(0));
  }

  private TicketService serviceWith(MaintenanceRules rules) {
    return serviceAt(TEN_AM, rules);
  }

  private TicketService serviceAt(Instant now, MaintenanceRules rules) {
    return new TicketService(
        tickets,
        notes,
        technicians,
        docks,
        boats,
        rules,
        slaDeadlines,
        rulesOfUse,
        Clock.fixed(now, ZONE),
        mock(ApplicationEventPublisher.class));
  }

  private static Boat boat(BoatState state, BoatStatus status) {
    return Boat.restore(
        UUID.randomUUID(), "B-07", BoatType.STANDARD, UNIVERSITY.id(), state, status);
  }

  private static BoatStatus mooredAt(Berth berth) {
    return new BoatStatus(64, berth.dockId(), null, true, true, List.of("MOTOR_OVERHEAT"));
  }

  private Ticket openedTicket() {
    ArgumentCaptor<Ticket> ticket = ArgumentCaptor.forClass(Ticket.class);
    verify(tickets).save(ticket.capture());
    return ticket.getValue();
  }

  @Test
  void aBoatThatNeedsRepairGetsARepairTicketFromTheTechnicianOfItsDock() {
    Boat boat = boat(BoatState.REPAIR_REQUIRED, mooredAt(MARKET_BERTH));

    service.onBoatStateChanged(new BoatStateChanged(boat, BoatState.AVAILABLE));

    Ticket ticket = openedTicket();
    assertThat(ticket.boatId()).isEqualTo(boat.id());
    assertThat(ticket.type()).isEqualTo(TicketType.REPAIR);
    assertThat(ticket.status()).isEqualTo(TicketStatus.OPEN);
    assertThat(ticket.technicianId()).isEqualTo(TIAGO.id());
    assertThat(ticket.openedAt()).isEqualTo(TEN_AM);
    // BR18: REPAIR 24 h within 08:00-22:00 -> 12 h today, 12 h tomorrow from 08:00
    assertThat(ticket.dueAt()).isEqualTo(Instant.parse("2026-11-27T20:00:00Z"));
  }

  @Test
  void aBoatOnTheCanalGoesToTheTechnicianOfTheNearestDockThatHasOne() {
    Position nearUniversity = new Position(40.6437, -8.6420);
    Boat boat =
        boat(
            BoatState.TOW_REQUIRED,
            new BoatStatus(0, null, nearUniversity, true, false, List.of()));

    service.onBoatStateChanged(new BoatStateChanged(boat, BoatState.IN_USE));

    Ticket ticket = openedTicket();
    assertThat(ticket.type()).isEqualTo(TicketType.TOW);
    assertThat(ticket.technicianId()).isEqualTo(RUI.id());
    assertThat(ticket.onSiteDueAt()).isEqualTo(Instant.parse("2026-11-26T10:30:00Z"));
  }

  @Test
  void aBoatWithoutReadingsIsLocatedAtItsHomeDock() {
    Boat boat = boat(BoatState.CHARGE_REQUIRED, null);

    service.onBoatStateChanged(new BoatStateChanged(boat, BoatState.IN_USE));

    assertThat(openedTicket().technicianId()).isEqualTo(RUI.id());
  }

  @Test
  void aStateThatNeedsNoTechnicianOpensNoTicket() {
    Boat boat = boat(BoatState.AVAILABLE, mooredAt(MARKET_BERTH));

    service.onBoatStateChanged(new BoatStateChanged(boat, BoatState.CHARGING));

    verify(tickets, never()).save(any());
  }

  @Test
  void aBoatWithAnOpenTicketOfTheSameTypeGetsNoSecondOne() {
    Boat boat = boat(BoatState.REPAIR_REQUIRED, mooredAt(MARKET_BERTH));
    when(tickets.existsByBoatIdAndTypeAndStatus(boat.id(), TicketType.REPAIR, TicketStatus.OPEN))
        .thenReturn(true);

    service.onBoatStateChanged(new BoatStateChanged(boat, BoatState.CHARGING));

    verify(tickets, never()).save(any());
  }

  @Test
  void withoutTechniciansTheTicketIsOpenedUnassigned() {
    when(technicians.findAllLockedForAssignment()).thenReturn(List.of());
    Boat boat = boat(BoatState.REPAIR_REQUIRED, mooredAt(MARKET_BERTH));

    service.onBoatStateChanged(new BoatStateChanged(boat, BoatState.AVAILABLE));

    assertThat(openedTicket().technicianId()).isNull();
  }

  @Test
  void theTicketListNamesEachTechnician() {
    Ticket assigned = ticketFor(TIAGO.id());
    Ticket unassigned = ticketFor(null);
    when(tickets.findAllByOrderByDueAtAsc()).thenReturn(List.of(assigned, unassigned));

    assertThat(service.findAll())
        .extracting(TicketDetails::technicianName)
        .containsExactly("Tiago Ferreira", null);
  }

  private static Ticket ticketFor(UUID technicianId) {
    return new Ticket(
        UUID.randomUUID(),
        UUID.randomUUID(),
        TicketType.CHARGE,
        TicketStatus.OPEN,
        technicianId,
        TEN_AM,
        TEN_AM,
        null,
        null);
  }

  /** US-26: a new ticket counts its SLA within the hours in force; 19:00 is 19:00Z in winter. */
  @Test
  @Requirement("BRK-70")
  void aNewTicketUsesTheHoursInForce() {
    when(rulesOfUse.current())
        .thenReturn(
            RulesOfUse.of(
                90,
                LocalTime.of(8, 0),
                LocalTime.of(20, 0),
                Map.of(BoatType.STANDARD, 18, BoatType.XL, 21)));
    Boat boat = boat(BoatState.CHARGE_REQUIRED, mooredAt(MARKET_BERTH));

    serviceAt(Instant.parse("2026-11-26T19:00:00Z"), MaintenanceRules.DEFAULT)
        .onBoatStateChanged(new BoatStateChanged(boat, BoatState.AVAILABLE));

    // BR18: CHARGE 2 h within 08:00-20:00 -> 1 h today, 1 h tomorrow from 08:00
    Ticket ticket = openedTicket();
    assertThat(ticket.type()).isEqualTo(TicketType.CHARGE);
    assertThat(ticket.dueAt()).isEqualTo(Instant.parse("2026-11-27T09:00:00Z"));
  }

  @Test
  @Requirement("BRK-70")
  void theDeadlineComesFromTheSlaTheClientManagerSet() {
    when(slaDeadlines.policyFor(TicketType.REPAIR))
        .thenReturn(SlaPolicy.of(TicketType.REPAIR, Duration.ofHours(1)));
    Boat boat = boat(BoatState.REPAIR_REQUIRED, mooredAt(MARKET_BERTH));

    service.onBoatStateChanged(new BoatStateChanged(boat, BoatState.AVAILABLE));

    assertThat(openedTicket().dueAt()).isEqualTo(Instant.parse("2026-11-26T11:00:00Z"));
  }

  @Test
  void aFailureWhileOpeningATicketIsLoggedAndNotThrown() {
    when(tickets.save(any(Ticket.class))).thenThrow(new IllegalStateException("store is down"));
    Boat boat = boat(BoatState.REPAIR_REQUIRED, mooredAt(MARKET_BERTH));

    assertThatCode(
            () -> service.onBoatStateChanged(new BoatStateChanged(boat, BoatState.AVAILABLE)))
        .doesNotThrowAnyException();
  }

  /** A database error while storing the ticket fails the boat change it belongs to. */
  @Test
  void aDatabaseErrorWhileOpeningATicketIsRethrown() {
    DataAccessException down = new DataAccessResourceFailureException("database is down");
    when(tickets.save(any(Ticket.class))).thenThrow(down);
    Boat boat = boat(BoatState.REPAIR_REQUIRED, mooredAt(MARKET_BERTH));

    assertThatThrownBy(
            () -> service.onBoatStateChanged(new BoatStateChanged(boat, BoatState.AVAILABLE)))
        .isSameAs(down);
  }

  /** A database error while choosing the technician also fails the boat change. */
  @Test
  void aDatabaseErrorWhileChoosingTheTechnicianIsRethrown() {
    DataAccessException down = new DataAccessResourceFailureException("database is down");
    when(technicians.findAllLockedForAssignment()).thenThrow(down);
    Boat boat = boat(BoatState.TOW_REQUIRED, mooredAt(MARKET_BERTH));

    assertThatThrownBy(
            () -> service.onBoatStateChanged(new BoatStateChanged(boat, BoatState.IN_USE)))
        .isSameAs(down);
    verify(tickets, never()).save(any(Ticket.class));
  }

  /** A non-database failure while choosing; a database error would fail the boat change instead. */
  @Test
  void aNonDatabaseFailureWhileChoosingTheTechnicianStillOpensTheTicketUnassigned() {
    when(technicians.findAllLockedForAssignment())
        .thenThrow(new IllegalStateException("technicians unavailable"));
    Boat boat = boat(BoatState.TOW_REQUIRED, mooredAt(MARKET_BERTH));

    service.onBoatStateChanged(new BoatStateChanged(boat, BoatState.IN_USE));

    Ticket ticket = openedTicket();
    assertThat(ticket.type()).isEqualTo(TicketType.TOW);
    assertThat(ticket.technicianId()).isNull();
    assertThat(ticket.dueAt()).isEqualTo(Instant.parse("2026-11-26T12:00:00Z"));
  }

  /**
   * US-06: unlike opening a ticket, closing the tickets of a retired boat is not best effort; a
   * failure is thrown, so the boat is not retired with its tickets still open.
   */
  @Test
  @Requirement("BRK-48")
  void aFailureWhileClosingTheTicketsOfARetiredBoatFailsTheRetirement() {
    Boat retired = boat(BoatState.RETIRED, mooredAt(MARKET_BERTH));
    when(tickets.findLockedByBoatIdAndStatus(retired.id(), TicketStatus.OPEN))
        .thenThrow(new IllegalStateException("store is down"));

    assertThatThrownBy(
            () ->
                service.onBoatStateChanged(
                    new BoatStateChanged(retired, BoatState.REPAIR_REQUIRED)))
        .isInstanceOf(IllegalStateException.class);
  }

  /** The fleet's state change succeeds even when maintenance fails while handling it. */
  @Test
  void aTelemetryReadingIsStoredEvenWhenTheTicketCannotBeOpened() {
    when(tickets.save(any(Ticket.class))).thenThrow(new IllegalStateException("store is down"));
    BoatRepository boatRepository = mock(BoatRepository.class);
    Boat available = boat(BoatState.AVAILABLE, mooredAt(MARKET_BERTH));
    when(boatRepository.findByCode("B-07")).thenReturn(Optional.of(available));
    when(boatRepository.saveAndFlush(any(Boat.class))).thenAnswer(call -> call.getArgument(0));
    // Like Spring, the maintenance listener gets only the state changes, not the other events.
    ApplicationEventPublisher events =
        event -> {
          if (event instanceof BoatStateChanged change) {
            service.onBoatStateChanged(change);
          }
        };
    BoatService fleet =
        new BoatService(
            boatRepository, mock(DockRepository.class), mock(BerthRepository.class), events);

    Optional<Boat> updated = fleet.recordStatus("B-07", mooredAt(MARKET_BERTH));

    assertThat(updated).map(Boat::state).contains(BoatState.REPAIR_REQUIRED);
    verify(boatRepository).saveAndFlush(updated.get());
  }

  @Test
  @Requirement("BRK-62")
  void anUnassignedTicketIsAssignedOnceATechnicianCanTakeIt() {
    Boat boat = boat(BoatState.REPAIR_REQUIRED, mooredAt(MARKET_BERTH));
    Ticket pending = ticketForBoat(boat.id(), null);
    when(tickets.findByStatusAndTechnicianIdIsNullOrderByDueAtAsc(TicketStatus.OPEN))
        .thenReturn(List.of(pending));
    when(boats.findById(boat.id())).thenReturn(Optional.of(boat));

    int assigned = service.assignUnassignedTickets();

    assertThat(assigned).isEqualTo(1);
    Ticket ticket = openedTicket();
    assertThat(ticket.id()).isEqualTo(pending.id());
    assertThat(ticket.technicianId()).isEqualTo(TIAGO.id());
    assertThat(ticket.dueAt()).isEqualTo(pending.dueAt());
  }

  @Test
  @Requirement("BRK-62")
  void aTicketStaysUnassignedWhileNoTechnicianExists() {
    when(technicians.findAllLockedForAssignment()).thenReturn(List.of());
    Boat boat = boat(BoatState.REPAIR_REQUIRED, mooredAt(MARKET_BERTH));
    when(tickets.findByStatusAndTechnicianIdIsNullOrderByDueAtAsc(TicketStatus.OPEN))
        .thenReturn(List.of(ticketForBoat(boat.id(), null)));
    when(boats.findById(boat.id())).thenReturn(Optional.of(boat));

    assertThat(service.assignUnassignedTickets()).isZero();
    verify(tickets, never()).save(any());
  }

  private static Ticket ticketForBoat(UUID boatId, UUID technicianId) {
    return new Ticket(
        UUID.randomUUID(),
        boatId,
        TicketType.REPAIR,
        TicketStatus.OPEN,
        technicianId,
        TEN_AM,
        TEN_AM.plus(Duration.ofHours(24)),
        null,
        null);
  }

  // --- US-38: the problem the end user reported goes on the boat's REPAIR ticket ---

  private Ticket anOpenRepairTicketOf(UUID boatId) {
    return Ticket.open(
        boatId,
        TicketType.REPAIR,
        null,
        TEN_AM,
        SlaPolicy.DEFAULTS.get(TicketType.REPAIR),
        RulesOfUse.DEFAULT.operatingHours(),
        ZONE);
  }

  @Requirement("BRK-61")
  @Test
  void aReportGoesOnTheRepairTicketOfTheBoat() {
    UUID boat = UUID.randomUUID();
    Ticket repair = anOpenRepairTicketOf(boat);
    when(tickets.findByBoatIdAndTypeAndStatus(boat, TicketType.REPAIR, TicketStatus.OPEN))
        .thenReturn(Optional.of(repair));

    service.onBoatProblemReported(new BoatProblemReported(boat, ProblemCategory.ENGINE, "Noisy"));

    assertThat(repair.reportedProblem())
        .contains(new ReportedProblem(ProblemCategory.ENGINE, "Noisy"));
    verify(tickets).save(repair);
  }

  @Requirement("BRK-61")
  @Test
  void aReportGoesOnTheRepairTicketAlreadyOpen() {
    UUID boat = UUID.randomUUID();
    Ticket alreadyOpen = anOpenRepairTicketOf(boat);
    when(tickets.findByBoatIdAndTypeAndStatus(boat, TicketType.REPAIR, TicketStatus.OPEN))
        .thenReturn(Optional.of(alreadyOpen));

    service.onBoatProblemReported(new BoatProblemReported(boat, ProblemCategory.HULL, null));

    assertThat(alreadyOpen.reportedProblem())
        .contains(new ReportedProblem(ProblemCategory.HULL, null));
    verify(tickets, never()).save(argThat(t -> t != alreadyOpen));
  }

  @Requirement("BRK-61")
  @Test
  void aReportWithoutARepairTicketChangesNothing() {
    UUID boat = UUID.randomUUID();
    when(tickets.findByBoatIdAndTypeAndStatus(boat, TicketType.REPAIR, TicketStatus.OPEN))
        .thenReturn(Optional.empty());

    service.onBoatProblemReported(new BoatProblemReported(boat, ProblemCategory.OTHER, "?"));

    verify(tickets, never()).save(any(Ticket.class));
  }
}
