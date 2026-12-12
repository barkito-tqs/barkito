package pt.ua.tqs.barkito.maintenance.models;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import pt.ua.tqs.barkito.fleet.models.ProblemCategory;
import pt.ua.tqs.barkito.rules.models.OperatingHours;

/**
 * Work for a Field Technician on one boat (US-21). The technician is null only when no Field
 * Technician exists to take it; the on-site deadline exists only for towing (BR18); the closing
 * time exists once the ticket is closed, for the time-to-repair KPI (US-22); the overdue time once
 * the ticket has missed its SLA deadline (US-24); the arrival on site and its missed target only
 * for towing (US-25).
 */
@Entity
@Table(name = "ticket")
public class Ticket {

  @Id private UUID id;

  @Column(name = "boat_id", nullable = false)
  private UUID boatId;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private TicketType type;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private TicketStatus status;

  @Column(name = "technician_id")
  private UUID technicianId;

  @Column(name = "opened_at", nullable = false)
  private Instant openedAt;

  @Column(name = "due_at", nullable = false)
  private Instant dueAt;

  @Column(name = "on_site_due_at")
  private Instant onSiteDueAt;

  @Column(name = "closed_at")
  private Instant closedAt;

  @Column(name = "overdue_at")
  private Instant overdueAt;

  /** US-25: when the technician arrived on site for a TOW ticket, null until they did. */
  @Column(name = "arrived_at")
  private Instant arrivedAt;

  /** US-25: when the TOW ticket was found past its on-site deadline, null while within it. */
  @Column(name = "on_site_overdue_at")
  private Instant onSiteOverdueAt;

  /** US-38: what the end user reported when ending a trip, null when nobody did. */
  @Enumerated(EnumType.STRING)
  @Column(name = "reported_category")
  private ProblemCategory reportedCategory;

  @Column(name = "reported_note")
  private String reportedNote;

  protected Ticket() {}

  public Ticket(
      UUID id,
      UUID boatId,
      TicketType type,
      TicketStatus status,
      UUID technicianId,
      Instant openedAt,
      Instant dueAt,
      Instant onSiteDueAt,
      Instant closedAt) {
    this.id = Objects.requireNonNull(id);
    this.boatId = Objects.requireNonNull(boatId);
    this.type = Objects.requireNonNull(type);
    this.status = Objects.requireNonNull(status);
    this.technicianId = technicianId;
    this.openedAt = Objects.requireNonNull(openedAt);
    this.dueAt = Objects.requireNonNull(dueAt);
    this.onSiteDueAt = onSiteDueAt;
    this.closedAt = closedAt;
  }

  /** A new open ticket with the SLA deadlines of its policy (BR18). */
  public static Ticket open(
      UUID boatId,
      TicketType type,
      UUID technicianId,
      Instant openedAt,
      SlaPolicy policy,
      OperatingHours hours,
      ZoneId zone) {
    return new Ticket(
        UUID.randomUUID(),
        boatId,
        type,
        TicketStatus.OPEN,
        technicianId,
        openedAt,
        policy.dueAt(openedAt, hours, zone),
        policy.onSiteDueAt(openedAt).orElse(null),
        null);
  }

  /**
   * US-38: keeps what the end user reported with the boat. A blank note counts as none; a later
   * report replaces an earlier one.
   */
  public void reportProblem(ProblemCategory category, String note) {
    this.reportedCategory = Objects.requireNonNull(category);
    this.reportedNote = note == null || note.isBlank() ? null : note.strip();
  }

  /** US-38: the problem the end user reported, empty when nobody did. */
  public Optional<ReportedProblem> reportedProblem() {
    return Optional.ofNullable(reportedCategory)
        .map(category -> new ReportedProblem(category, reportedNote));
  }

  public UUID id() {
    return id;
  }

  public UUID boatId() {
    return boatId;
  }

  public TicketType type() {
    return type;
  }

  public TicketStatus status() {
    return status;
  }

  public UUID technicianId() {
    return technicianId;
  }

  public Instant openedAt() {
    return openedAt;
  }

  public Instant dueAt() {
    return dueAt;
  }

  public Instant onSiteDueAt() {
    return onSiteDueAt;
  }

  public Instant closedAt() {
    return closedAt;
  }

  /** When the ticket was found past its SLA deadline, or null while it is within it (US-24). */
  public Instant overdueAt() {
    return overdueAt;
  }

  public boolean isOverdue() {
    return overdueAt != null;
  }

  public Instant arrivedAt() {
    return arrivedAt;
  }

  public boolean hasArrived() {
    return arrivedAt != null;
  }

  /** When the TOW ticket was found past its on-site deadline, or null while within it (BR18). */
  public Instant onSiteOverdueAt() {
    return onSiteOverdueAt;
  }

  /**
   * US-25: the technician arrived on site for the open TOW ticket at {@code at}. BR18: on site at
   * 30:00 the target is met, at 30:01 it is breached. The arrival is recorded once.
   *
   * @return whether the on-site target was breached now, so the operator is alerted once
   */
  public boolean recordArrival(Instant at) {
    if (type != TicketType.TOW) {
      throw new TicketActionRefusedException("Only a TOW ticket records an arrival on site.");
    }
    if (!isOpen()) {
      throw new TicketActionRefusedException("This ticket is already closed.");
    }
    if (hasArrived()) {
      throw new TicketActionRefusedException("The arrival on site is already recorded.");
    }
    boolean breachedNow = markOnSiteOverdueAt(at);
    this.arrivedAt = Objects.requireNonNull(at);
    return breachedNow;
  }

  /**
   * BR18: marks the open TOW ticket as having missed its on-site target when {@code at} is past its
   * on-site deadline and nobody arrived yet. A ticket is marked once.
   *
   * @return whether the ticket missed its on-site target now, so the operator is alerted once
   */
  public boolean markOnSiteOverdueAt(Instant at) {
    if (!isOpen()
        || type != TicketType.TOW
        || onSiteDueAt == null
        || hasArrived()
        || onSiteOverdueAt != null
        || !at.isAfter(onSiteDueAt)) {
      return false;
    }
    this.onSiteOverdueAt = at;
    return true;
  }

  /** Assigns the ticket to a technician (BR17); its deadlines do not change. */
  public void assignTo(UUID newTechnicianId) {
    this.technicianId = newTechnicianId;
  }

  /**
   * US-23: the operator hands the open ticket to another technician, whatever their open tickets
   * (BR17); its deadlines do not change. A closed ticket cannot be reassigned.
   */
  public void reassignTo(UUID newTechnicianId) {
    if (!isOpen()) {
      throw new TicketActionRefusedException("A closed ticket cannot be reassigned.");
    }
    assignTo(Objects.requireNonNull(newTechnicianId));
  }

  /**
   * BR18: marks the open ticket overdue when {@code at} is past its SLA deadline: closed at 2:00:00
   * of a 2-hour SLA it is met, at 2:00:01 breached. A ticket is marked once.
   *
   * @return whether the ticket became overdue now, so the operator is alerted once
   */
  public boolean markOverdueAt(Instant at) {
    if (!isOpen() || isOverdue() || !at.isAfter(dueAt)) {
      return false;
    }
    this.overdueAt = at;
    return true;
  }

  /**
   * US-22: closes the ticket at {@code at}, marking it overdue first if it missed its SLA deadline
   * (BR18). A closed ticket cannot be closed again.
   */
  public void close(Instant at) {
    if (!isOpen()) {
      throw new TicketActionRefusedException("This ticket is already closed.");
    }
    markOverdueAt(at);
    this.status = TicketStatus.CLOSED;
    this.closedAt = at;
  }

  public boolean isOpen() {
    return status == TicketStatus.OPEN;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof Ticket ticket && id.equals(ticket.id);
  }

  @Override
  public int hashCode() {
    return id.hashCode();
  }
}
