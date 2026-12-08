package pt.ua.tqs.barkito.maintenance.models;

/** SLA deadlines that break one of their limits (US-28). */
public class InvalidSlaDeadlinesException extends RuntimeException {

  InvalidSlaDeadlinesException(String message) {
    super(message);
  }
}
