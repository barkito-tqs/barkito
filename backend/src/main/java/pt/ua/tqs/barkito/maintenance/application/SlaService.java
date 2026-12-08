package pt.ua.tqs.barkito.maintenance.application;

import java.time.Clock;
import java.time.Duration;
import java.util.EnumMap;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.tqs.barkito.maintenance.models.SlaDeadline;
import pt.ua.tqs.barkito.maintenance.models.SlaDeadlines;
import pt.ua.tqs.barkito.maintenance.models.SlaPolicy;
import pt.ua.tqs.barkito.maintenance.models.TicketType;
import pt.ua.tqs.barkito.maintenance.repository.SlaDeadlineRepository;

/**
 * The SLA deadlines the client manager sets (US-28, BR18). A ticket reads its deadline when it
 * opens, so a change applies to the tickets opened afterwards and never to those already open.
 */
@Service
public class SlaService {

  private final SlaDeadlineRepository deadlines;
  private final Clock clock;

  public SlaService(SlaDeadlineRepository deadlines, Clock clock) {
    this.deadlines = deadlines;
    this.clock = clock;
  }

  /** The deadlines in force now, read from the database on every call. */
  @Transactional(readOnly = true)
  public SlaDeadlines current() {
    Map<TicketType, Duration> current = new EnumMap<>(TicketType.class);
    for (SlaDeadline deadline : deadlines.findAll()) {
      current.put(deadline.ticketType(), deadline.deadline());
    }
    return new SlaDeadlines(current);
  }

  /** Replaces every deadline (last write wins); returns what is now in force. */
  @Transactional
  public SlaDeadlines change(SlaDeadlines changed) {
    for (SlaDeadline deadline : deadlines.findAll()) {
      deadline.change(changed.deadline(deadline.ticketType()), clock.instant());
    }
    return current();
  }

  /** BR18: the policy a ticket of this type opens with now. */
  @Transactional(readOnly = true)
  public SlaPolicy policyFor(TicketType type) {
    return deadlines
        .findById(type)
        .map(deadline -> SlaPolicy.of(type, deadline.deadline()))
        .orElseThrow(() -> new IllegalStateException("No SLA deadline for " + type + " tickets"));
  }
}
