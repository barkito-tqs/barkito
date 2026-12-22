package pt.ua.tqs.barkito.maintenance.repository;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import pt.ua.tqs.barkito.maintenance.models.Ticket;
import pt.ua.tqs.barkito.maintenance.models.TicketStatus;
import pt.ua.tqs.barkito.maintenance.models.TicketType;

public interface TicketRepository extends JpaRepository<Ticket, UUID> {

  /** Every ticket, ordered by SLA deadline. */
  List<Ticket> findAllByOrderByDueAtAsc();

  /** The tickets of a technician in a status, ordered by SLA deadline (US-22). */
  List<Ticket> findByStatusAndTechnicianIdOrderByDueAtAsc(TicketStatus status, UUID technicianId);

  /** The number of tickets of a technician in a status. */
  long countByStatusAndTechnicianId(TicketStatus status, UUID technicianId);

  /** The tickets in a status that have no technician, ordered by SLA deadline. */
  List<Ticket> findByStatusAndTechnicianIdIsNullOrderByDueAtAsc(TicketStatus status);

  /** The tickets in a status past their SLA deadline that are not marked overdue yet (US-24). */
  List<Ticket> findByStatusAndOverdueAtIsNullAndDueAtBefore(TicketStatus status, Instant now);

  /**
   * The tickets in a status past their on-site deadline that nobody arrived at and that are not
   * marked as having missed it yet (US-25).
   */
  List<Ticket> findByStatusAndArrivedAtIsNullAndOnSiteOverdueAtIsNullAndOnSiteDueAtBefore(
      TicketStatus status, Instant now);

  /** US-31: the tickets whose SLA deadline is from {@code start} until before {@code end}. */
  List<Ticket> findByDueAtGreaterThanEqualAndDueAtLessThan(Instant start, Instant end);

  /** US-31: the tickets of a type closed from {@code start} until before {@code end}. */
  List<Ticket> findByTypeAndClosedAtGreaterThanEqualAndClosedAtLessThan(
      TicketType type, Instant start, Instant end);

  /** Whether the boat has a ticket of this type in this status. */
  boolean existsByBoatIdAndTypeAndStatus(UUID boatId, TicketType type, TicketStatus status);

  /** US-38: the open ticket of this type of the boat; a boat has at most one per type. */
  Optional<Ticket> findByBoatIdAndTypeAndStatus(UUID boatId, TicketType type, TicketStatus status);

  /**
   * The ticket, with its row locked until the transaction ends, so that a note and a closing of one
   * ticket cannot interleave.
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<Ticket> findLockedById(UUID id);

  /**
   * US-06: the tickets of a boat in a status, with their rows locked until the transaction ends.
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  List<Ticket> findLockedByBoatIdAndStatus(UUID boatId, TicketStatus status);
}
