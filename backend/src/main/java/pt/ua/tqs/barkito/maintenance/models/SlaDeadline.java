package pt.ua.tqs.barkito.maintenance.models;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;

/** The SLA deadline of one ticket type, as the client manager set it (US-28, BR18). */
@Entity
@Table(name = "sla_deadline")
public class SlaDeadline {

  @Id
  @Enumerated(EnumType.STRING)
  @Column(name = "ticket_type")
  private TicketType ticketType;

  @Column(name = "deadline_minutes")
  private int deadlineMinutes;

  @Column(name = "updated_at")
  private Instant updatedAt;

  protected SlaDeadline() {}

  /** Sets the deadline checked by {@link SlaDeadlines}; tickets already open keep theirs. */
  public void change(Duration deadline, Instant at) {
    this.deadlineMinutes = Math.toIntExact(deadline.toMinutes());
    this.updatedAt = at;
  }

  public TicketType ticketType() {
    return ticketType;
  }

  public Duration deadline() {
    return Duration.ofMinutes(deadlineMinutes);
  }
}
