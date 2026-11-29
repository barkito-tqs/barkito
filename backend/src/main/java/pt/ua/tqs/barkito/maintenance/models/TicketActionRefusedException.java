package pt.ua.tqs.barkito.maintenance.models;

/** The ticket's state or type does not allow the requested action. */
public class TicketActionRefusedException extends RuntimeException {

  public TicketActionRefusedException(String message) {
    super(message);
  }
}
