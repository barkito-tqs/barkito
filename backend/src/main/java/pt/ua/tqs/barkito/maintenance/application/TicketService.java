package pt.ua.tqs.barkito.maintenance.application;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.application.DockDetails;
import pt.ua.tqs.barkito.fleet.application.DockService;
import pt.ua.tqs.barkito.fleet.models.Boat;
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
import pt.ua.tqs.barkito.maintenance.models.TicketType;
import pt.ua.tqs.barkito.maintenance.repository.FieldTechnicianRepository;
import pt.ua.tqs.barkito.maintenance.repository.TicketNoteRepository;
import pt.ua.tqs.barkito.maintenance.repository.TicketRepository;

/**
 * US-21: opens a ticket whenever a boat enters a state that waits for a Field Technician, assigns
 * it (BR17) and gives it an SLA deadline (BR18). US-22: each technician works on their own tickets:
 * lists them, adds notes and closes them.
 */
@Service
public class TicketService {

  private static final Logger LOG = LoggerFactory.getLogger(TicketService.class);

  private final TicketRepository tickets;
  private final TicketNoteRepository notes;
  private final FieldTechnicianRepository technicians;
  private final DockService docks;
  private final BoatService boats;
  private final MaintenanceRules rules;
  private final Clock clock;

  public TicketService(
      TicketRepository tickets,
      TicketNoteRepository notes,
      FieldTechnicianRepository technicians,
      DockService docks,
      BoatService boats,
      MaintenanceRules rules,
      Clock clock) {
    this.tickets = tickets;
    this.notes = notes;
    this.technicians = technicians;
    this.docks = docks;
    this.boats = boats;
    this.rules = rules;
    this.clock = clock;
  }

  /**
   * Opens the ticket for the state the boat entered, unless the state needs none or the boat
   * already has an open ticket of that type. {@code synchronized} so that two state changes of the
   * same boat cannot open the same ticket twice.
   *
   * <p>The listener runs inside the fleet's state change, after the boat is stored. A failure here
   * is logged and not thrown, so that a maintenance problem never fails a telemetry reading or an
   * operator action that already happened. A failure to pick the technician still opens the ticket,
   * unassigned; only a failure to store the ticket loses it.
   */
  @EventListener
  public synchronized void onBoatStateChanged(BoatStateChanged event) {
    Boat boat = event.boat();
    try {
      TicketType.forState(boat.state())
          .filter(type -> !tickets.existsOpen(boat.id(), type))
          .ifPresent(type -> open(boat, type));
    } catch (RuntimeException e) {
      LOG.error("Could not open the ticket of boat {} in {}", boat.code(), boat.state(), e);
    }
  }

  private void open(Boat boat, TicketType type) {
    Optional<FieldTechnician> technician = technicianFor(boat, type);
    tickets.save(
        Ticket.open(
            boat.id(),
            type,
            technician.map(FieldTechnician::id).orElse(null),
            clock.instant(),
            rules.slaPolicyFor(type),
            rules.operatingHours(),
            clock.getZone()));
  }

  /**
   * The technician for a new ticket (BR17), or empty when none can take it. A failure while
   * choosing is logged and leaves the ticket unassigned, so that {@link #assignUnassignedTickets}
   * can assign it later.
   */
  private Optional<FieldTechnician> technicianFor(Boat boat, TicketType type) {
    try {
      Optional<FieldTechnician> technician = chooseTechnician(boat);
      if (technician.isEmpty()) {
        LOG.warn("No Field Technician to assign the {} ticket of boat {}", type, boat.code());
      }
      return technician;
    } catch (RuntimeException e) {
      LOG.error(
          "Could not assign the {} ticket of boat {}; it stays unassigned", type, boat.code(), e);
      return Optional.empty();
    }
  }

  /**
   * BR17: assigns the open tickets that were opened while no Field Technician could take them. The
   * SLA deadlines do not change. Nothing calls it yet: US-39 will, when the operator assigns
   * technicians to docks.
   *
   * @return how many tickets were assigned
   */
  public synchronized int assignUnassignedTickets() {
    int assigned = 0;
    for (Ticket ticket : tickets.findOpenUnassigned()) {
      Optional<UUID> technician =
          boats.findById(ticket.boatId()).flatMap(this::chooseTechnician).map(FieldTechnician::id);
      if (technician.isPresent()) {
        tickets.save(ticket.assignTo(technician.get()));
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
    UUID dockId = mooredAt(boat, allDocks).orElse(null);
    Position position = locate(boat, dockId, dockPositions);

    List<FieldTechnician> everyTechnician = technicians.findAll();
    Map<UUID, Long> openTickets =
        everyTechnician.stream()
            .collect(
                Collectors.toMap(FieldTechnician::id, t -> tickets.countOpenByTechnician(t.id())));
    return new TechnicianAssignment(
            everyTechnician, openTickets, dockPositions, rules.maxOpenTicketsPerTechnician())
        .choose(dockId, position);
  }

  /** The dock whose berth the latest reading reports the boat moored in, if any. */
  private static Optional<UUID> mooredAt(Boat boat, List<DockDetails> allDocks) {
    Optional<UUID> berthId = boat.status().map(BoatStatus::berthId);
    return berthId.flatMap(
        berth ->
            allDocks.stream()
                .filter(d -> d.berths().stream().anyMatch(b -> b.id().equals(berth)))
                .map(d -> d.dock().id())
                .findFirst());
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
  public List<TicketDetails> findAll() {
    Map<UUID, String> names =
        technicians.findAll().stream()
            .collect(Collectors.toMap(FieldTechnician::id, FieldTechnician::name));
    return tickets.findAll().stream()
        .map(ticket -> details(ticket, names.get(ticket.technicianId())))
        .toList();
  }

  /** US-22: the open tickets of the signed-in technician, ordered by SLA deadline. */
  public List<TicketDetails> findAssignedTo(String idpSubject) {
    FieldTechnician technician = signedIn(idpSubject);
    return tickets.findOpenByTechnician(technician.id()).stream()
        .map(ticket -> details(ticket, technician.name()))
        .toList();
  }

  /**
   * US-22: records what the technician did on one of their open tickets, which stays open. The
   * ticket is checked again under the same lock as {@link #close}, so a note never lands on a
   * ticket that closed meanwhile.
   */
  public TicketDetails addNote(String idpSubject, UUID ticketId, String text) {
    FieldTechnician technician = signedIn(idpSubject);
    Ticket ticket;
    synchronized (this) {
      ticket = openTicketOf(technician, ticketId);
      notes.save(TicketNote.write(ticket.id(), technician.id(), text, clock.instant()));
    }
    return details(ticket, technician.name());
  }

  /**
   * US-22: closes one of the technician's open tickets and records the closing time. Closing a
   * CHARGE ticket moves the boat to CHARGING (transition 14); closing a REPAIR ticket returns it to
   * service following BR20 (transition 19). A boat that has already left the state the ticket
   * waited for (for example, retired meanwhile) is not moved again, so the ticket still closes. TOW
   * and RETURN tickets close with US-25.
   *
   * <p>The boat changes first, outside this service's lock: the fleet publishes the change to
   * {@link #onBoatStateChanged} while holding its own lock, so taking the two locks in the other
   * order here could deadlock. If the fleet refuses the change, the ticket stays open. The two
   * changes are not one transaction until persistence arrives (BRK-413): if storing the closed
   * ticket fails after the boat moved, closing it again succeeds, because the boat no longer waits.
   */
  public TicketDetails close(String idpSubject, UUID ticketId) {
    FieldTechnician technician = signedIn(idpSubject);
    Ticket ticket = openTicketOf(technician, ticketId);
    if (ticket.type() == TicketType.TOW || ticket.type() == TicketType.RETURN) {
      throw new TicketActionRefusedException(
          ticket.type() + " tickets are closed with towing and recovery (US-25).");
    }
    if (boatStillWaitsFor(ticket)) {
      if (ticket.type() == TicketType.CHARGE) {
        boats.pluggedInByTechnician(ticket.boatId());
      } else {
        boats.repaired(ticket.boatId());
      }
    }
    Ticket closed;
    synchronized (this) {
      Ticket current =
          tickets.findById(ticketId).orElseThrow(() -> new TicketNotFoundException(ticketId));
      closed = tickets.save(current.close(clock.instant()));
    }
    return details(closed, technician.name());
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

  /** One of the technician's tickets, still open; another technician's ticket is not found. */
  private Ticket openTicketOf(FieldTechnician technician, UUID ticketId) {
    Ticket ticket =
        tickets
            .findById(ticketId)
            .filter(t -> technician.id().equals(t.technicianId()))
            .orElseThrow(() -> new TicketNotFoundException(ticketId));
    if (!ticket.isOpen()) {
      throw new TicketActionRefusedException("This ticket is already closed.");
    }
    return ticket;
  }

  private TicketDetails details(Ticket ticket, String technicianName) {
    String boatCode = boats.findById(ticket.boatId()).map(Boat::code).orElse(null);
    return new TicketDetails(ticket, boatCode, technicianName, notes.findByTicketId(ticket.id()));
  }
}
