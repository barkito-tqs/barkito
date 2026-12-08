package pt.ua.tqs.barkito.maintenance.controller;

import jakarta.validation.constraints.NotNull;
import java.util.Map;
import pt.ua.tqs.barkito.maintenance.models.SlaDeadlines;
import pt.ua.tqs.barkito.maintenance.models.TicketType;

/**
 * The SLA deadline of every ticket type, in whole minutes, as the client manager sends it (US-28).
 * The limits are checked by {@link SlaDeadlines#ofMinutes}, so a value out of them is 422.
 */
public record SlaDeadlinesRequest(@NotNull Map<TicketType, Integer> deadlineMinutes) {

  /** The deadlines, with their limits checked. */
  SlaDeadlines toDeadlines() {
    return SlaDeadlines.ofMinutes(deadlineMinutes);
  }
}
