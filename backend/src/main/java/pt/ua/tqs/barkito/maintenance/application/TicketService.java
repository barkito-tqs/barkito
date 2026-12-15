package pt.ua.tqs.barkito.maintenance.application;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.tqs.barkito.alerts.models.AlertType;
import pt.ua.tqs.barkito.alerts.models.DashboardChange;
import pt.ua.tqs.barkito.alerts.models.DashboardChanged;
import pt.ua.tqs.barkito.alerts.models.OperatorAlert;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.application.DockDetails;
import pt.ua.tqs.barkito.fleet.application.DockService;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatProblemReported;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStateChanged;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.Dock;
import pt.ua.tqs.barkito.fleet.models.Position;
import pt.ua.tqs.barkito.maintenance.models.FieldTechnician;
import pt.ua.tqs.barkito.maintenance.models.MaintenanceRules;
import pt.ua.tqs.barkito.maintenance.models.TechnicianAssignment;
import pt.ua.tqs.barkito.maintenance.models.Ticket;
import pt.ua.tqs.barkito.maintenance.models.TicketActionRefusedException;
import pt.ua.tqs.barkito.maintenance.models.TicketNote;
import pt.ua.tqs.barkito.maintenance.models.TicketStatus;
import pt.ua.tqs.barkito.maintenance.models.TicketType;
import pt.ua.tqs.barkito.maintenance.repository.FieldTechnicianRepository;
import pt.ua.tqs.barkito.maintenance.repository.TicketNoteRepository;
import pt.ua.tqs.barkito.maintenance.repository.TicketRepository;
import pt.ua.tqs.barkito.rules.application.RulesService;

/**
 * US-21: opens a ticket whenever a boat enters a state that waits for a Field Technician, assigns
 * it (BR17) and gives it an SLA deadline (BR18). US-22: each technician works on their own tickets:
 * lists them, adds notes and closes them. US-24: a ticket past its SLA deadline is marked overdue
 * and the operator is alerted. US-25: towing and recovery, with the arrival on site. US-23: the
 * operator reassigns an open ticket. US-06: the open tickets of a retired boat are closed. Each use
 * case is one transaction.
 */
@Service
@Transactional
public class TicketService {

  private static final Logger LOG = LoggerFactory.getLogger(TicketService.class);

  private final TicketRepository tickets;
  private final TicketNoteRepository notes;
  private final FieldTechnicianRepository technicians;
  private final DockService docks;
  private final BoatService boats;
  private final MaintenanceRules rules;
  private final SlaService slaDeadlines;
  private final RulesService rulesOfUse;
  private final Clock clock;
  private final ApplicationEventPublisher events;

  public TicketService(
      TicketRepository tickets,
      TicketNoteRepository notes,
      FieldTechnicianRepository technicians,
      DockService docks,
      BoatService boats,
      MaintenanceRules rules,
      SlaService slaDeadlines,
      RulesService rulesOfUse,
      Clock clock,
      ApplicationEventPublisher events) {
    this.tickets = tickets;
    this.notes = notes;
    this.technicians = technicians;
    this.docks = docks;
    this.boats = boats;
    this.rules = rules;
    this.slaDeadlines = slaDeadlines;
    this.rulesOfUse = rulesOfUse;
    this.clock = clock;
    this.events = events;
  }

  /** US-31: the tickets whose SLA deadline is from {@code start} until before {@code end}. */
  @Transactional(readOnly = true)
  public List<Ticket> ticketsDueBetween(Instant start, Instant end) {
    return tickets.findByDueAtGreaterThanEqualAndDueAtLessThan(start, end);
  }

  /** US-31: the REPAIR tickets closed from {@code start} until before {@code end}. */
  @Transactional(readOnly = true)
  public List<Ticket> repairsClosedBetween(Instant start, Instant end) {
    return tickets.findByTypeAndClosedAtGreaterThanEqualAndClosedAtLessThan(
        TicketType.REPAIR, start, end);
  }

  /**
   * US-38: an end user reported a problem when ending a trip, after which the boat went to
   * REPAIR_REQUIRED, so its REPAIR ticket is open: opened by {@link #onBoatStateChanged} in the
   * same transaction, or already open because of a fault. The report goes on that ticket.
   */
  @EventListener
  public void onBoatProblemReported(BoatProblemReported event) {
    tickets
        .findByBoatIdAndTypeAndStatus(event.boatId(), TicketType.REPAIR, TicketStatus.OPEN)
        .ifPresentOrElse(
            ticket -> {
              ticket.reportProblem(event.category(), event.note());
              tickets.save(ticket);
            },
            () ->
                LOG.warn(
                    "No open REPAIR ticket for boat {} to report a problem on", event.boatId()));
  }

  /**
   * Opens the ticket for the state the boat entered, unless the state needs none or the boat
   * already has an open ticket of that type. The boat's version keeps two state changes of the same
   * boat from running together, so they cannot open the same ticket twice.
   *
   * <p>The listener runs inside the fleet's state change, in its transaction, so the boat and its
   * ticket commit together. A failure that is not a database error is logged and not thrown, so
   * that a maintenance problem does not fail a telemetry reading or an operator action. A database
   * error is rethrown: it leaves the transaction unable to commit, so the boat change fails as a
   * whole.
   */
  @EventListener
  public void onBoatStateChanged(BoatStateChanged event) {
    Boat boat = event.boat();
    if (boat.state() == BoatState.RETIRED) {
      // Not caught below: a boat is retired only together with the closing of its tickets.
      closeTicketsOfRetired(boat);
      return;
    }
    try {
      TicketType.forState(boat.state())
          .filter(
              type -> !tickets.existsByBoatIdAndTypeAndStatus(boat.id(), type, TicketStatus.OPEN))
          .ifPresent(type -> open(boat, type));
    } catch (DataAccessException e) {
      throw e;
    } catch (RuntimeException e) {
      LOG.error("Could not open the ticket of boat {} in {}", boat.code(), boat.state(), e);
    }
  }

  /**
   * US-06: a retired boat leaves the fleet, so its open tickets are closed at once; they leave the
   * technicians' lists and no longer count towards their maximum (BR17). The tickets are read with
   * a row lock, so a technician closing one at the same time does not interleave. Any failure is
   * thrown, so the boat stays in its state when its tickets cannot be closed.
   */
  private void closeTicketsOfRetired(Boat boat) {
    for (Ticket ticket : tickets.findLockedByBoatIdAndStatus(boat.id(), TicketStatus.OPEN)) {
      ticket.close(clock.instant());
      ticketsChanged(tickets.save(ticket));
    }
  }

  private void open(Boat boat, TicketType type) {
    Optional<FieldTechnician> technician = technicianFor(boat, type);
    Ticket ticket =
        tickets.save(
            Ticket.open(
                boat.id(),
                type,
                technician.map(FieldTechnician::id).orElse(null),
                clock.instant(),
                slaDeadlines.policyFor(type),
                rulesOfUse.current().operatingHours(),
                clock.getZone()));
    ticketsChanged(ticket);
  }

  /**
   * The technician for a new ticket (BR17), or empty when none can take it. A failure while
   * choosing that is not a database error is logged and leaves the ticket unassigned, so that
   * {@link #assignUnassignedTickets} can assign it later. A database error is rethrown, and fails
   * the boat change as a whole.
   */
  private Optional<FieldTechnician> technicianFor(Boat boat, TicketType type) {
    try {
      Optional<FieldTechnician> technician = chooseTechnician(boat);
      if (technician.isEmpty()) {
        LOG.warn("No Field Technician to assign the {} ticket of boat {}", type, boat.code());
      }
      return technician;
    } catch (DataAccessException e) {
      throw e;
    } catch (RuntimeException e) {
      LOG.error(
          "Could not assign the {} ticket of boat {}; it stays unassigned", type, boat.code(), e);
      return Optional.empty();
    }
  }

  /**
   * BR17: assigns the open tickets that were opened while no Field Technician could take them. The
   * SLA deadlines do not change. Called when the operator moves a technician to a dock (US-39).
   *
   * @return how many tickets were assigned
   */
  public int assignUnassignedTickets() {
    // Taken first, so that two runs, or a run and a new ticket, wait for each other and never
    // assign the same ticket twice or count the same open tickets.
    technicians.findAllLockedForAssignment();
    int assigned = 0;
    for (Ticket ticket :
        tickets.findByStatusAndTechnicianIdIsNullOrderByDueAtAsc(TicketStatus.OPEN)) {
      Optional<UUID> technician =
          boats.findById(ticket.boatId()).flatMap(this::chooseTechnician).map(FieldTechnician::id);
      if (technician.isPresent()) {
        ticket.assignTo(technician.get());
        ticketsChanged(tickets.save(ticket));
        assigned++;
      }
    }
    return assigned;
  }

  private Optional<FieldTechnician> chooseTechnician(Boat boat) {
    List<DockDetails> allDocks = docks.findAll();
    Map<UUID, Position> dockPositions =
        allDocks.stream()
            .map(DockDetails::dock)
            .collect(Collectors.toMap(Dock::id, Dock::position));
    UUID dockId = boat.status().map(BoatStatus::dockId).orElse(null);
    Position position = locate(boat, dockId, dockPositions);

    List<FieldTechnician> everyTechnician = technicians.findAllLockedForAssignment();
    Map<UUID, Long> openTickets =
        everyTechnician.stream()
            .collect(
                Collectors.toMap(
                    FieldTechnician::id,
                    t -> tickets.countByStatusAndTechnicianId(TicketStatus.OPEN, t.id())));
    return new TechnicianAssignment(
            everyTechnician, openTickets, dockPositions, rules.maxOpenTicketsPerTechnician())
        .choose(dockId, position);
  }

  /**
   * Where the boat is: its dock when moored, else the position it last reported, else its home
   * dock, else unknown (null).
   */
  private static Position locate(Boat boat, UUID dockId, Map<UUID, Position> dockPositions) {
    if (dockId != null) {
      return dockPositions.get(dockId);
    }
    return boat.status()
        .map(BoatStatus::position)
        .orElseGet(() -> dockPositions.get(boat.homeDockId()));
  }

  /** The operator's ticket list, ordered by SLA deadline. */
  @Transactional(readOnly = true)
  public List<TicketDetails> findAll() {
    Map<UUID, String> names =
        technicians.findAllByOrderByNameAsc().stream()
            .collect(Collectors.toMap(FieldTechnician::id, FieldTechnician::name));
    return tickets.findAllByOrderByDueAtAsc().stream()
        .map(ticket -> details(ticket, names.get(ticket.technicianId())))
        .toList();
  }

  /** US-22: the open tickets of the signed-in technician, ordered by SLA deadline. */
  @Transactional(readOnly = true)
  public List<TicketDetails> findAssignedTo(String idpSubject) {
    FieldTechnician technician = signedIn(idpSubject);
    return tickets
        .findByStatusAndTechnicianIdOrderByDueAtAsc(TicketStatus.OPEN, technician.id())
        .stream()
        .map(ticket -> details(ticket, technician.name()))
        .toList();
  }

  /**
   * US-22: records what the technician did on one of their open tickets, which stays open. The
   * ticket is read with a row lock, as in {@link #close}, so a note never lands on a ticket that
   * closed meanwhile.
   */
  public TicketDetails addNote(String idpSubject, UUID ticketId, String text) {
    FieldTechnician technician = signedIn(idpSubject);
    Ticket ticket = openTicketOf(technician, ticketId);
    notes.save(TicketNote.write(ticket.id(), technician.id(), text, clock.instant()));
    return details(ticket, technician.name());
  }

  /**
   * US-22: closes one of the technician's open tickets and records the closing time. Closing a
   * CHARGE ticket moves the boat to CHARGING (transition 14); closing a REPAIR ticket returns it to
   * service following BR20 (transition 19). TOW and RETURN tickets need the berth the boat was
   * moored in; see {@link #close(String, UUID, UUID)}.
   */
  public TicketDetails close(String idpSubject, UUID ticketId) {
    return close(idpSubject, ticketId, null);
  }

  /**
   * US-22 and US-25: closes one of the technician's open tickets and records the closing time, as
   * {@link #close(String, UUID)}. A TOW or RETURN ticket moors its boat in the berth the technician
   * chose, and the boat then follows BR20 (transitions 23 and 24); a TOW ticket closes only once
   * the arrival on site is recorded. A boat that has already left the state the ticket waited for
   * (for example, retired meanwhile) is not moved again and needs no berth, so the ticket still
   * closes.
   *
   * <p>The ticket is read with a row lock, which a concurrent note or closing waits for. The boat
   * changes first, then the ticket, and both commit together: if the fleet refuses the change, the
   * ticket stays open, and if storing the closed ticket fails, the boat does not move.
   *
   * @param berthId the berth a towed or brought back boat was moored in, null for other tickets
   */
  public TicketDetails close(String idpSubject, UUID ticketId, UUID berthId) {
    FieldTechnician technician = signedIn(idpSubject);
    Ticket ticket = openTicketOf(technician, ticketId);
    if (ticket.type() == TicketType.TOW && !ticket.hasArrived()) {
      throw new TicketActionRefusedException(
          "Record the arrival on site before closing a TOW ticket.");
    }
    if (boatStillWaitsFor(ticket)) {
      moveBoatOnClosing(ticket, berthId);
    }
    boolean wasOverdue = ticket.isOverdue();
    ticket.close(clock.instant());
    if (!wasOverdue && ticket.isOverdue()) {
      alertOverdue(ticket);
    }
    Ticket closed = tickets.save(ticket);
    ticketsChanged(closed);
    return details(closed, technician.name());
  }

  private void moveBoatOnClosing(Ticket ticket, UUID berthId) {
    switch (ticket.type()) {
      case CHARGE -> boats.pluggedInByTechnician(ticket.boatId());
      case REPAIR -> boats.repaired(ticket.boatId());
      case TOW, RETURN -> {
        if (berthId == null) {
          throw new TicketActionRefusedException("Choose the berth the boat is moored in.");
        }
        boats.moored(ticket.boatId(), berthId);
      }
    }
  }

  /**
   * US-25: the technician arrived on site for one of their open TOW tickets. Arriving past the
   * on-site deadline (BR18) alerts the operator, unless the missed target was already found. The
   * ticket is read with a row lock, as in {@link #close}.
   */
  public TicketDetails recordArrival(String idpSubject, UUID ticketId) {
    FieldTechnician technician = signedIn(idpSubject);
    Ticket ticket = openTicketOf(technician, ticketId);
    boolean missedNow = ticket.recordArrival(clock.instant());
    Ticket arrived = tickets.save(ticket);
    if (missedNow) {
      alertMissedOnSiteTarget(arrived);
    }
    ticketsChanged(arrived);
    return details(arrived, technician.name());
  }

  /**
   * US-23: hands an open ticket to another technician, who then finds it in their list. The maximum
   * of open tickets (BR17) does not apply: the operator decides. The ticket is read with a row
   * lock, so a reassignment and a closing of the same ticket do not interleave.
   */
  public TicketDetails reassign(UUID ticketId, UUID technicianId) {
    FieldTechnician technician =
        technicians
            .findById(technicianId)
            .orElseThrow(() -> new FieldTechnicianNotFoundException(technicianId));
    Ticket ticket =
        tickets
            .findLockedById(ticketId)
            .orElseThrow(() -> TicketNotFoundException.noSuchTicket(ticketId));
    ticket.reassignTo(technician.id());
    Ticket reassigned = tickets.save(ticket);
    ticketsChanged(reassigned);
    return details(reassigned, technician.name());
  }

  /** US-24: the open tickets past their SLA deadline that are not marked overdue yet. */
  @Transactional(readOnly = true)
  public List<UUID> breachedTickets() {
    return tickets
        .findByStatusAndOverdueAtIsNullAndDueAtBefore(TicketStatus.OPEN, clock.instant())
        .stream()
        .map(Ticket::id)
        .toList();
  }

  /**
   * US-24: marks the ticket overdue if it is still open and past its SLA deadline (BR18), and
   * alerts the operator once the mark commits. The ticket is read with a row lock, so a closing at
   * the same time either comes first, and the ticket is no longer open, or waits for the mark.
   */
  public void markOverdue(UUID ticketId) {
    Optional<Ticket> ticket = tickets.findLockedById(ticketId);
    if (ticket.isPresent() && ticket.get().markOverdueAt(clock.instant())) {
      alertOverdue(tickets.save(ticket.get()));
    }
  }

  /** US-25: the open TOW tickets past their on-site deadline that nobody arrived at yet. */
  @Transactional(readOnly = true)
  public List<UUID> missedOnSiteTargets() {
    return tickets
        .findByStatusAndArrivedAtIsNullAndOnSiteOverdueAtIsNullAndOnSiteDueAtBefore(
            TicketStatus.OPEN, clock.instant())
        .stream()
        .map(Ticket::id)
        .toList();
  }

  /**
   * US-25: marks the TOW ticket as having missed its on-site target if it is still open, nobody
   * arrived and it is past its on-site deadline (BR18), and alerts the operator once. The ticket is
   * read with a row lock, so an arrival at the same time either comes first or waits for the mark.
   */
  public void markOnSiteOverdue(UUID ticketId) {
    Optional<Ticket> ticket = tickets.findLockedById(ticketId);
    if (ticket.isPresent() && ticket.get().markOnSiteOverdueAt(clock.instant())) {
      alertMissedOnSiteTarget(tickets.save(ticket.get()));
    }
  }

  /** US-30: the operator dashboard reloads the tickets once this transaction commits. */
  private void ticketsChanged(Ticket ticket) {
    events.publishEvent(new DashboardChanged(DashboardChange.TICKETS, ticket.id()));
  }

  private void alertOverdue(Ticket ticket) {
    String boatCode = boats.findById(ticket.boatId()).map(Boat::code).orElse("unknown");
    events.publishEvent(
        new OperatorAlert(
            AlertType.TICKET_OVERDUE,
            ticket.id(),
            "The %s ticket of boat %s missed its SLA deadline.".formatted(ticket.type(), boatCode),
            ticket.overdueAt()));
  }

  private void alertMissedOnSiteTarget(Ticket ticket) {
    String boatCode = boats.findById(ticket.boatId()).map(Boat::code).orElse("unknown");
    events.publishEvent(
        new OperatorAlert(
            AlertType.TICKET_OVERDUE,
            ticket.id(),
            "The %s ticket of boat %s missed its on-site target."
                .formatted(ticket.type(), boatCode),
            ticket.onSiteOverdueAt()));
  }

  private boolean boatStillWaitsFor(Ticket ticket) {
    return boats
        .findById(ticket.boatId())
        .map(Boat::state)
        .filter(ticket.type()::isWaitingIn)
        .isPresent();
  }

  private FieldTechnician signedIn(String idpSubject) {
    return technicians
        .findByIdpSubject(idpSubject)
        .orElseThrow(FieldTechnicianNotFoundException::new);
  }

  /**
   * One of the technician's tickets, still open and locked until the transaction ends; another
   * technician's ticket is not found.
   */
  private Ticket openTicketOf(FieldTechnician technician, UUID ticketId) {
    Ticket ticket =
        tickets
            .findLockedById(ticketId)
            .filter(t -> technician.id().equals(t.technicianId()))
            .orElseThrow(() -> new TicketNotFoundException(ticketId));
    if (!ticket.isOpen()) {
      throw new TicketActionRefusedException("This ticket is already closed.");
    }
    return ticket;
  }

  private TicketDetails details(Ticket ticket, String technicianName) {
    Optional<Boat> boat = boats.findById(ticket.boatId());
    return new TicketDetails(
        ticket,
        boat.map(Boat::code).orElse(null),
        technicianName,
        notes.findByTicketIdOrderByCreatedAtAsc(ticket.id()),
        boat.flatMap(Boat::status).map(BoatStatus::dockId).orElse(null));
  }
}
