package pt.ua.tqs.barkito.maintenance.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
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
import pt.ua.tqs.barkito.alerts.models.AlertType;
import pt.ua.tqs.barkito.alerts.models.OperatorAlert;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.application.DockService;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.maintenance.models.FieldTechnician;
import pt.ua.tqs.barkito.maintenance.models.MaintenanceRules;
import pt.ua.tqs.barkito.maintenance.models.Ticket;
import pt.ua.tqs.barkito.maintenance.models.TicketActionRefusedException;
import pt.ua.tqs.barkito.maintenance.models.TicketStatus;
import pt.ua.tqs.barkito.maintenance.models.TicketType;
import pt.ua.tqs.barkito.maintenance.repository.FieldTechnicianRepository;
import pt.ua.tqs.barkito.maintenance.repository.TicketNoteRepository;
import pt.ua.tqs.barkito.maintenance.repository.TicketRepository;
import pt.ua.tqs.barkito.rules.application.RulesService;
import pt.ua.tqs.barkito.rules.models.RulesOfUse;

/** US-25: a Field Technician tows or brings back a boat left on the canal. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@Requirement("BRK-67")
class TicketServiceTowingTest {

  private static final ZoneId ZONE = ZoneId.of("Europe/Lisbon");
  private static final Instant NOW = Instant.parse("2026-11-26T09:40:00Z");
  private static final Duration ON_SITE = Duration.ofMinutes(30);
  private static final String TIAGO_SUBJECT = "dev-technician";

  private static final FieldTechnician TIAGO =
      new FieldTechnician(UUID.randomUUID(), TIAGO_SUBJECT, "Tiago Ferreira", UUID.randomUUID());
  private static final UUID BERTH = UUID.randomUUID();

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
            Clock.fixed(NOW, ZONE),
            events);
    when(rulesOfUse.current()).thenReturn(RulesOfUse.DEFAULT);
    when(technicians.findByIdpSubject(TIAGO_SUBJECT)).thenReturn(Optional.of(TIAGO));
    when(tickets.save(any(Ticket.class))).thenAnswer(call -> call.getArgument(0));
  }

  private static Boat boatIn(BoatState state) {
    return Boat.restore(
        UUID.randomUUID(), "B-21", BoatType.STANDARD, UUID.randomUUID(), state, null);
  }

  /** An open ticket of Tiago on the boat, opened {@code minutesAgo} before now. */
  private Ticket ticket(Boat boat, TicketType type, long minutesAgo) {
    when(boats.findById(boat.id())).thenReturn(Optional.of(boat));
    Instant opened = NOW.minus(Duration.ofMinutes(minutesAgo));
    Ticket ticket =
        new Ticket(
            UUID.randomUUID(),
            boat.id(),
            type,
            TicketStatus.OPEN,
            TIAGO.id(),
            opened,
            opened.plus(Duration.ofHours(2)),
            type == TicketType.TOW ? opened.plus(ON_SITE) : null,
            null);
    when(tickets.findLockedById(ticket.id())).thenReturn(Optional.of(ticket));
    return ticket;
  }

  @Test
  void closingATowTicketMoorsTheBoatInTheChosenBerth() {
    Boat boat = boatIn(BoatState.TOW_REQUIRED);
    Ticket tow = ticket(boat, TicketType.TOW, 20);
    service.recordArrival(TIAGO_SUBJECT, tow.id());

    TicketDetails details = service.close(TIAGO_SUBJECT, tow.id(), BERTH);

    verify(boats).moored(boat.id(), BERTH);
    assertThat(details.ticket().status()).isEqualTo(TicketStatus.CLOSED);
    assertThat(details.ticket().closedAt()).isEqualTo(NOW);
  }

  @Test
  void closingAReturnTicketMoorsTheBoatInTheChosenBerth() {
    Boat boat = boatIn(BoatState.RETURN_REQUIRED);
    Ticket recovery = ticket(boat, TicketType.RETURN, 20);

    service.close(TIAGO_SUBJECT, recovery.id(), BERTH);

    verify(boats).moored(boat.id(), BERTH);
  }

  @Test
  void aTowTicketIsNotClosedBeforeTheArrivalNorABoatWaitingWithoutABerth() {
    Ticket tow = ticket(boatIn(BoatState.TOW_REQUIRED), TicketType.TOW, 20);
    Ticket recovery = ticket(boatIn(BoatState.RETURN_REQUIRED), TicketType.RETURN, 20);

    assertThatThrownBy(() -> service.close(TIAGO_SUBJECT, tow.id(), BERTH))
        .isInstanceOf(TicketActionRefusedException.class)
        .hasMessageContaining("arrival");
    assertThatThrownBy(() -> service.close(TIAGO_SUBJECT, recovery.id(), null))
        .isInstanceOf(TicketActionRefusedException.class)
        .hasMessageContaining("berth");
    verify(boats, never()).moored(any(), any());
    verify(tickets, never()).save(any());
  }

  @Test
  void aTicketWhoseBoatWasRetiredClosesWithoutABerth() {
    Ticket recovery = ticket(boatIn(BoatState.RETIRED), TicketType.RETURN, 20);

    assertThat(service.close(TIAGO_SUBJECT, recovery.id(), null).ticket().status())
        .isEqualTo(TicketStatus.CLOSED);
    verify(boats, never()).moored(any(), any());
  }

  @Test
  void anArrivalWithinThirtyMinutesRaisesNoAlert() {
    Ticket tow = ticket(boatIn(BoatState.TOW_REQUIRED), TicketType.TOW, 30);

    TicketDetails details = service.recordArrival(TIAGO_SUBJECT, tow.id());

    assertThat(details.ticket().arrivedAt()).isEqualTo(NOW);
    verify(events, never()).publishEvent(any(OperatorAlert.class));
  }

  /** The job finds the missed target first; the late arrival does not alert again. */
  @Test
  void aMissedOnSiteTargetAlertsTheOperatorOnce() {
    Ticket tow = ticket(boatIn(BoatState.TOW_REQUIRED), TicketType.TOW, 31);
    when(tickets.findByStatusAndArrivedAtIsNullAndOnSiteOverdueAtIsNullAndOnSiteDueAtBefore(
            TicketStatus.OPEN, NOW))
        .thenReturn(List.of(tow));

    assertThat(service.missedOnSiteTargets()).containsExactly(tow.id());
    service.markOnSiteOverdue(tow.id());
    service.recordArrival(TIAGO_SUBJECT, tow.id());

    ArgumentCaptor<Object> published = ArgumentCaptor.forClass(Object.class);
    verify(events, atLeastOnce()).publishEvent(published.capture());
    assertThat(published.getAllValues())
        .filteredOn(OperatorAlert.class::isInstance)
        .map(OperatorAlert.class::cast)
        .singleElement()
        .satisfies(
            alert -> {
              assertThat(alert.type()).isEqualTo(AlertType.TICKET_OVERDUE);
              assertThat(alert.message()).contains("B-21", "on-site target");
            });
    assertThat(tow.onSiteOverdueAt()).isEqualTo(NOW);
  }

  @Test
  void aLateArrivalAlertsTheOperator() {
    Ticket tow = ticket(boatIn(BoatState.TOW_REQUIRED), TicketType.TOW, 31);

    service.recordArrival(TIAGO_SUBJECT, tow.id());

    verify(events, times(1)).publishEvent(any(OperatorAlert.class));
  }
}
