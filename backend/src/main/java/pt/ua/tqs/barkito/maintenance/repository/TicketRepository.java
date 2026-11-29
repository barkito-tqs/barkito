package pt.ua.tqs.barkito.maintenance.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import pt.ua.tqs.barkito.maintenance.models.Ticket;
import pt.ua.tqs.barkito.maintenance.models.TicketType;

/** Stores tickets; the in-memory implementation is replaced by Spring Data JPA in BRK-413. */
public interface TicketRepository {

  Ticket save(Ticket ticket);

  /** Every ticket, ordered by SLA deadline. */
  List<Ticket> findAll();

  Optional<Ticket> findById(UUID id);

  /** The open tickets assigned to a technician, ordered by SLA deadline (US-22). */
  List<Ticket> findOpenByTechnician(UUID technicianId);

  /** The number of open tickets assigned to a technician. */
  long countOpenByTechnician(UUID technicianId);

  /** The open tickets that have no technician, ordered by SLA deadline. */
  List<Ticket> findOpenUnassigned();

  /** Whether the boat already has an open ticket of this type. */
  boolean existsOpen(UUID boatId, TicketType type);
}
