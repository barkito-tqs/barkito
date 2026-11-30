package pt.ua.tqs.barkito.maintenance.application;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import pt.ua.tqs.barkito.fleet.application.DockDetails;
import pt.ua.tqs.barkito.fleet.application.DockNotFoundException;
import pt.ua.tqs.barkito.fleet.application.DockService;
import pt.ua.tqs.barkito.maintenance.models.FieldTechnician;
import pt.ua.tqs.barkito.maintenance.repository.FieldTechnicianRepository;

/**
 * US-39: the operator puts each Field Technician in charge of one dock, which BR17 uses to assign
 * new tickets. A dock has at most one technician; open tickets keep their technician.
 */
@Service
public class FieldTechnicianService {

  private final FieldTechnicianRepository technicians;
  private final DockService docks;
  private final TicketService tickets;

  public FieldTechnicianService(
      FieldTechnicianRepository technicians, DockService docks, TicketService tickets) {
    this.technicians = technicians;
    this.docks = docks;
    this.tickets = tickets;
  }

  /** Every Field Technician with their assigned dock, ordered by name. */
  public List<FieldTechnician> findAll() {
    return technicians.findAll();
  }

  /**
   * Moves the technician to an existing dock that has no other technician. Tickets left unassigned
   * because nobody could take them are assigned again, since the move may change that. {@code
   * synchronized} so that two moves cannot put two technicians on the same dock.
   */
  public synchronized FieldTechnician assignDock(UUID technicianId, UUID dockId) {
    FieldTechnician technician =
        technicians
            .findById(technicianId)
            .orElseThrow(() -> new FieldTechnicianNotFoundException(technicianId));
    DockDetails dock = docks.findById(dockId).orElseThrow(() -> new DockNotFoundException(dockId));
    Optional<FieldTechnician> inCharge =
        technicians.findAll().stream()
            .filter(other -> other.isAssignedTo(dockId) && !other.id().equals(technicianId))
            .findFirst();
    if (inCharge.isPresent()) {
      throw new DockAlreadyAssignedException(dock.dock().name(), inCharge.get().name());
    }
    FieldTechnician moved = technicians.save(technician.movedTo(dockId));
    tickets.assignUnassignedTickets();
    return moved;
  }
}
