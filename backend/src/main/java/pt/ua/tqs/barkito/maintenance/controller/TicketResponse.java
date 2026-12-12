package pt.ua.tqs.barkito.maintenance.controller;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import pt.ua.tqs.barkito.maintenance.application.TicketDetails;
import pt.ua.tqs.barkito.maintenance.models.ReportedProblem;
import pt.ua.tqs.barkito.maintenance.models.Ticket;
import pt.ua.tqs.barkito.maintenance.models.TicketStatus;
import pt.ua.tqs.barkito.maintenance.models.TicketType;

/**
 * A ticket; the technician is null when none could be assigned, the on-site deadline exists for
 * TOW, and the closing time once the ticket is closed. Overdue once it missed its SLA deadline
 * (US-24), even if it was closed afterwards.
 */
public record TicketResponse(
    UUID id,
    UUID boatId,
    String boatCode,
    TicketType type,
    TicketStatus status,
    UUID technicianId,
    String technicianName,
    Instant openedAt,
    Instant dueAt,
    Instant onSiteDueAt,
    Instant closedAt,
    boolean overdue,
    Instant arrivedAt,
    boolean onSiteOverdue,
    UUID boatDockId,
    List<TicketNoteResponse> notes,
    ReportedProblem reportedProblem) {

  static TicketResponse from(TicketDetails details) {
    Ticket ticket = details.ticket();
    return new TicketResponse(
        ticket.id(),
        ticket.boatId(),
        details.boatCode(),
        ticket.type(),
        ticket.status(),
        ticket.technicianId(),
        details.technicianName(),
        ticket.openedAt(),
        ticket.dueAt(),
        ticket.onSiteDueAt(),
        ticket.closedAt(),
        ticket.isOverdue(),
        ticket.arrivedAt(),
        ticket.onSiteOverdueAt() != null,
        details.boatDockId(),
        details.notes().stream().map(TicketNoteResponse::from).toList(),
        ticket.reportedProblem().orElse(null));
  }
}
