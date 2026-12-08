package pt.ua.tqs.barkito.maintenance.models;

import java.time.Duration;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * The SLA deadline of each ticket type, the time a Field Technician has to close it, as the client
 * manager sets it (US-28, BR18).
 */
public record SlaDeadlines(Map<TicketType, Duration> deadlines) {

  /** The BR18 defaults, in force until the client manager changes them. */
  public static final SlaDeadlines DEFAULT = fromPolicies(SlaPolicy.DEFAULTS);

  public SlaDeadlines {
    deadlines = Map.copyOf(Objects.requireNonNull(deadlines));
  }

  /**
   * Builds the deadlines from whole minutes, checking every limit: each ticket type has one, each
   * is more than 0 and towing is closed after its technician must be on site. Throws {@link
   * InvalidSlaDeadlinesException}.
   */
  public static SlaDeadlines ofMinutes(Map<TicketType, Integer> minutes) {
    Objects.requireNonNull(minutes);
    Map<TicketType, Duration> deadlines = new EnumMap<>(TicketType.class);
    for (TicketType type : TicketType.values()) {
      Integer deadline = minutes.get(type);
      if (deadline == null) {
        throw new InvalidSlaDeadlinesException("The SLA deadline of " + type + " is missing.");
      }
      if (deadline <= 0) {
        throw new InvalidSlaDeadlinesException("Every SLA deadline must be more than 0 minutes.");
      }
      deadlines.put(type, Duration.ofMinutes(deadline));
    }
    if (deadlines.get(TicketType.TOW).compareTo(SlaPolicy.TOW_ON_SITE) <= 0) {
      throw new InvalidSlaDeadlinesException(
          "The TOW deadline must be more than the "
              + SlaPolicy.TOW_ON_SITE.toMinutes()
              + " minutes the technician has to be on site.");
    }
    return new SlaDeadlines(deadlines);
  }

  private static SlaDeadlines fromPolicies(Map<TicketType, SlaPolicy> policies) {
    Map<TicketType, Duration> deadlines = new EnumMap<>(TicketType.class);
    policies.forEach((type, policy) -> deadlines.put(type, policy.deadline()));
    return new SlaDeadlines(deadlines);
  }

  /** The deadline of a ticket type. */
  public Duration deadline(TicketType type) {
    return deadlines.get(type);
  }

  /** The policy a new ticket of this type opens with (BR18). */
  public SlaPolicy policyFor(TicketType type) {
    return SlaPolicy.of(type, deadline(type));
  }
}
