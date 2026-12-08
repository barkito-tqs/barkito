package pt.ua.tqs.barkito.maintenance.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.context.ApplicationEventPublisher;
import pt.ua.tqs.barkito.alerts.models.AlertType;
import pt.ua.tqs.barkito.alerts.models.OperatorAlert;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.application.DockService;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatTransitionRefusedException;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.maintenance.models.FieldTechnician;
import pt.ua.tqs.barkito.maintenance.models.MaintenanceRules;
import pt.ua.tqs.barkito.maintenance.models.Ticket;
import pt.ua.tqs.barkito.maintenance.models.TicketActionRefusedException;
import pt.ua.tqs.barkito.maintenance.models.TicketNote;
import pt.ua.tqs.barkito.maintenance.models.TicketStatus;
import pt.ua.tqs.barkito.maintenance.models.TicketType;
import pt.ua.tqs.barkito.maintenance.repository.FieldTechnicianRepository;
import pt.ua.tqs.barkito.maintenance.repository.TicketNoteRepository;
import pt.ua.tqs.barkito.maintenance.repository.TicketRepository;
import pt.ua.tqs.barkito.rules.application.RulesService;
import pt.ua.tqs.barkito.rules.models.RulesOfUse;

/** US-22: a Field Technician lists, annotates and closes their own tickets. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@Requirement("BRK-59")
class TicketServiceTechnicianTest {

  private static final ZoneId ZONE = ZoneId.of("Europe/Lisbon");
  private static final Instant NINE_FORTY = Instant.parse("2026-11-26T09:40:00Z");
  private static final String TIAGO_SUBJECT = "dev-technician";

  private static final FieldTechnician TIAGO =
      new FieldTechnician(UUID.randomUUID(), TIAGO_SUBJECT, "Tiago Ferreira", UUID.randomUUID());
  private static final FieldTechnician RUI =
      new FieldTechnician(UUID.randomUUID(), "dev-technician-rui", "Rui Matos", UUID.randomUUID());
  private static final Boat B_12 =
      Boat.restore(
          UUID.randomUUID(),
          "B-12",
          BoatType.STANDARD,
          UUID.randomUUID(),
          BoatState.CHARGE_REQUIRED,
          null);
  private static final Boat B_03 =
      Boat.restore(
          UUID.randomUUID(),
          "B-03",
          BoatType.STANDARD,
          UUID.randomUUID(),
          BoatState.REPAIR_REQUIRED,
          null);

  @Mock private TicketRepository tickets;

  @Mock private TicketNoteRepository notes;

  @Mock private FieldTechnicianRepository technicians;

  @Mock private DockService docks;

  @Mock private BoatService boats;

  @Mock private ApplicationEventPublisher events;

  @Mock private RulesService rulesOfUse;

  @Mock private SlaService slaDeadlines;

  private TicketService service;

  @BeforeEach
  void setUp() {
    service =
        new TicketService(
            tickets,
            notes,
            technicians,
            docks,
            boats,
            MaintenanceRules.DEFAULT,
            slaDeadlines,
            rulesOfUse,
            Clock.fixed(NINE_FORTY, ZONE),
            events);
    when(rulesOfUse.current()).thenReturn(RulesOfUse.DEFAULT);
    when(technicians.findByIdpSubject(TIAGO_SUBJECT)).thenReturn(Optional.of(TIAGO));
    when(boats.findById(B_12.id())).thenReturn(Optional.of(B_12));
    when(boats.findById(B_03.id())).thenReturn(Optional.of(B_03));
    when(tickets.save(any(Ticket.class))).thenAnswer(call -> call.getArgument(0));
  }

  /** A ticket on the boat that waits for its type: B-03 for REPAIR, B-12 for the others. */
  private Ticket ticket(TicketType type, FieldTechnician technician, TicketStatus status) {
    return ticket(type == TicketType.REPAIR ? B_03 : B_12, type, technician, status);
  }

  private Ticket ticket(
      Boat boat, TicketType type, FieldTechnician technician, TicketStatus status) {
    Instant opened = NINE_FORTY.minusSeconds(3600);
    Ticket ticket =
        new Ticket(
            UUID.randomUUID(),
            boat.id(),
            type,
            status,
            technician.id(),
            opened,
            opened.plusSeconds(7200),
            null,
            null);
    when(tickets.findLockedById(ticket.id())).thenReturn(Optional.of(ticket));
    return ticket;
  }

  @Test
  void aTechnicianSeesTheirOpenTicketsWithTheBoatCodeAndNotes() {
    Ticket charge = ticket(TicketType.CHARGE, TIAGO, TicketStatus.OPEN);
    TicketNote note = TicketNote.write(charge.id(), TIAGO.id(), "On my way", NINE_FORTY);
    when(tickets.findByStatusAndTechnicianIdOrderByDueAtAsc(TicketStatus.OPEN, TIAGO.id()))
        .thenReturn(List.of(charge));
    when(notes.findByTicketIdOrderByCreatedAtAsc(charge.id())).thenReturn(List.of(note));

    List<TicketDetails> mine = service.findAssignedTo(TIAGO_SUBJECT);

    assertThat(mine)
        .singleElement()
        .satisfies(
            details -> {
              assertThat(details.ticket()).isEqualTo(charge);
              assertThat(details.boatCode()).isEqualTo("B-12");
              assertThat(details.technicianName()).isEqualTo("Tiago Ferreira");
              assertThat(details.notes()).containsExactly(note);
            });
  }

  @Test
  void anAccountThatIsNotATechnicianHasNoTickets() {
    assertThatThrownBy(() -> service.findAssignedTo("dev-end_user"))
        .isInstanceOf(FieldTechnicianNotFoundException.class);
  }

  @Test
  void aNoteIsStoredAndTheTicketStaysOpen() {
    Ticket repair = ticket(TicketType.REPAIR, TIAGO, TicketStatus.OPEN);

    TicketDetails details = service.addNote(TIAGO_SUBJECT, repair.id(), " Needs the workshop ");

    ArgumentCaptor<TicketNote> note = ArgumentCaptor.forClass(TicketNote.class);
    verify(notes).save(note.capture());
    assertThat(note.getValue().text()).isEqualTo("Needs the workshop");
    assertThat(note.getValue().technicianId()).isEqualTo(TIAGO.id());
    assertThat(note.getValue().createdAt()).isEqualTo(NINE_FORTY);
    assertThat(details.ticket().isOpen()).isTrue();
    verify(tickets, never()).save(any());
  }

  @Test
  void anotherTechniciansTicketIsNotFound() {
    Ticket ruisTicket = ticket(TicketType.REPAIR, RUI, TicketStatus.OPEN);

    assertThatThrownBy(() -> service.addNote(TIAGO_SUBJECT, ruisTicket.id(), "Mine now"))
        .isInstanceOf(TicketNotFoundException.class);
    assertThatThrownBy(() -> service.close(TIAGO_SUBJECT, ruisTicket.id()))
        .isInstanceOf(TicketNotFoundException.class);
    assertThatThrownBy(() -> service.close(TIAGO_SUBJECT, UUID.randomUUID()))
        .isInstanceOf(TicketNotFoundException.class);
    verify(notes, never()).save(any());
  }

  @Test
  void aClosedTicketTakesNoNotesAndCannotBeClosedAgain() {
    Ticket closed = ticket(TicketType.CHARGE, TIAGO, TicketStatus.CLOSED);

    assertThatThrownBy(() -> service.addNote(TIAGO_SUBJECT, closed.id(), "Late note"))
        .isInstanceOf(TicketActionRefusedException.class);
    assertThatThrownBy(() -> service.close(TIAGO_SUBJECT, closed.id()))
        .isInstanceOf(TicketActionRefusedException.class);
    verifyNoInteractions(notes);
  }

  @Test
  void closingAChargeTicketPlugsTheBoatInAndRecordsTheClosingTime() {
    Ticket charge = ticket(TicketType.CHARGE, TIAGO, TicketStatus.OPEN);

    TicketDetails details = service.close(TIAGO_SUBJECT, charge.id());

    verify(boats).pluggedInByTechnician(B_12.id());
    assertThat(details.ticket().status()).isEqualTo(TicketStatus.CLOSED);
    assertThat(details.ticket().closedAt()).isEqualTo(NINE_FORTY);
  }

  @Test
  void closingARepairTicketReturnsTheBoatToService() {
    Ticket repair = ticket(TicketType.REPAIR, TIAGO, TicketStatus.OPEN);

    service.close(TIAGO_SUBJECT, repair.id());

    verify(boats).repaired(B_03.id());
    verify(tickets).save(any(Ticket.class));
  }

  @ParameterizedTest
  @EnumSource(
      value = TicketType.class,
      names = {"TOW", "RETURN"})
  void towAndReturnTicketsAreNotClosedHere(TicketType type) {
    Ticket ticket = ticket(type, TIAGO, TicketStatus.OPEN);

    assertThatThrownBy(() -> service.close(TIAGO_SUBJECT, ticket.id()))
        .isInstanceOf(TicketActionRefusedException.class)
        .hasMessageContaining("US-25");
    verify(boats, never()).pluggedInByTechnician(any());
    verify(boats, never()).repaired(any());
    verify(tickets, never()).save(any());
  }

  @Test
  void whenTheBoatRefusesTheTicketStaysOpen() {
    Ticket repair = ticket(TicketType.REPAIR, TIAGO, TicketStatus.OPEN);
    when(boats.repaired(B_03.id()))
        .thenThrow(new BoatTransitionRefusedException("B-12 still reports a fault: MOTOR."));

    assertThatThrownBy(() -> service.close(TIAGO_SUBJECT, repair.id()))
        .isInstanceOf(BoatTransitionRefusedException.class);
    verify(tickets, never()).save(any());
  }

  @ParameterizedTest
  @EnumSource(
      value = BoatState.class,
      names = {"CHARGING", "AVAILABLE", "RETIRED"})
  void aTicketWhoseBoatNoLongerWaitsClosesWithoutMovingTheBoat(BoatState state) {
    Boat moved =
        Boat.restore(UUID.randomUUID(), "B-07", BoatType.STANDARD, UUID.randomUUID(), state, null);
    when(boats.findById(moved.id())).thenReturn(Optional.of(moved));
    Ticket charge = ticket(moved, TicketType.CHARGE, TIAGO, TicketStatus.OPEN);
    Ticket repair = ticket(moved, TicketType.REPAIR, TIAGO, TicketStatus.OPEN);

    assertThat(service.close(TIAGO_SUBJECT, charge.id()).ticket().status())
        .isEqualTo(TicketStatus.CLOSED);
    assertThat(service.close(TIAGO_SUBJECT, repair.id()).ticket().status())
        .isEqualTo(TicketStatus.CLOSED);
    verify(boats, never()).pluggedInByTechnician(any());
    verify(boats, never()).repaired(any());
  }

  @Test
  void aTicketThatIsGoneWhenItsLockIsTakenIsNotFound() {
    Ticket charge = ticket(TicketType.CHARGE, TIAGO, TicketStatus.OPEN);
    when(tickets.findLockedById(charge.id())).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.close(TIAGO_SUBJECT, charge.id()))
        .isInstanceOf(TicketNotFoundException.class);
  }

  @Test
  @Requirement("BRK-66")
  void aTicketPastItsDeadlineIsMarkedOverdueAndTheOperatorIsAlertedOnce() {
    Ticket charge = ticket(TicketType.CHARGE, TIAGO, TicketStatus.OPEN);
    charge = overdueBy(charge);
    when(tickets.findLockedById(charge.id())).thenReturn(Optional.of(charge));

    service.markOverdue(charge.id());
    service.markOverdue(charge.id());

    ArgumentCaptor<OperatorAlert> alert = ArgumentCaptor.forClass(OperatorAlert.class);
    verify(events, times(1)).publishEvent(alert.capture());
    assertThat(charge.overdueAt()).isEqualTo(NINE_FORTY);
    assertThat(alert.getValue().type()).isEqualTo(AlertType.TICKET_OVERDUE);
    assertThat(alert.getValue().subjectId()).isEqualTo(charge.id());
    assertThat(alert.getValue().message()).contains("CHARGE", "B-12");
  }

  /** The same ticket, due one second before now. */
  private static Ticket overdueBy(Ticket ticket) {
    return new Ticket(
        ticket.id(),
        ticket.boatId(),
        ticket.type(),
        ticket.status(),
        ticket.technicianId(),
        ticket.openedAt(),
        NINE_FORTY.minusSeconds(1),
        null,
        null);
  }
}
