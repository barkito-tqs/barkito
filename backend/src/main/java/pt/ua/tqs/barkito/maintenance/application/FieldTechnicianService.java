package pt.ua.tqs.barkito.maintenance.application;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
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
@Transactional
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
  @Transactional(readOnly = true)
  public List<FieldTechnician> findAll() {
    return technicians.findAllByOrderByNameAsc();
  }

  /**
   * Moves the technician to an existing dock that has no other technician; the database keeps two
   * moves from putting two technicians on the same dock. Tickets left unassigned because nobody
   * could take them are assigned again, since the move may change that.
   */
  public FieldTechnician assignDock(UUID technicianId, UUID dockId) {
    FieldTechnician technician =
        technicians
            .findById(technicianId)
            .orElseThrow(() -> new FieldTechnicianNotFoundException(technicianId));
    DockDetails dock = docks.findById(dockId).orElseThrow(() -> new DockNotFoundException(dockId));
    Optional<FieldTechnician> inCharge =
        technicians.findAllByOrderByNameAsc().stream()
            .filter(other -> other.isAssignedTo(dockId) && !other.id().equals(technicianId))
            .findFirst();
    if (inCharge.isPresent()) {
      throw new DockAlreadyAssignedException(dock.dock().name(), inCharge.get().name());
    }
    FieldTechnician moved;
    try {
      moved = technicians.saveAndFlush(technician.movedTo(dockId));
    } catch (DataIntegrityViolationException e) {
      // Another technician took the dock between the check and the update.
      throw new DockAlreadyAssignedException(dock.dock().name(), "another technician");
    }
    tickets.assignUnassignedTickets();
    return moved;
  }
}
