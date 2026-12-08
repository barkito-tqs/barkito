package pt.ua.tqs.barkito.maintenance.controller;

import java.util.EnumMap;
import java.util.Map;
import pt.ua.tqs.barkito.maintenance.models.SlaDeadlines;
import pt.ua.tqs.barkito.maintenance.models.TicketType;

/** The SLA deadline of every ticket type in force, in whole minutes (US-28). */
public record SlaDeadlinesResponse(Map<TicketType, Long> deadlineMinutes) {

  static SlaDeadlinesResponse from(SlaDeadlines deadlines) {
    Map<TicketType, Long> minutes = new EnumMap<>(TicketType.class);
    deadlines.deadlines().forEach((type, deadline) -> minutes.put(type, deadline.toMinutes()));
    return new SlaDeadlinesResponse(minutes);
  }
}
