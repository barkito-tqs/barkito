package pt.ua.tqs.barkito.maintenance.application;

import java.util.UUID;

/** No such ticket, or not one assigned to the Field Technician who asks for it (US-22). */
public class TicketNotFoundException extends RuntimeException {

  public TicketNotFoundException(UUID ticketId) {
    super("Ticket " + ticketId + " is not one of your tickets.");
  }

  private TicketNotFoundException(String message) {
    super(message);
  }

  /** US-23: the operator named a ticket that does not exist. */
  public static TicketNotFoundException noSuchTicket(UUID ticketId) {
    return new TicketNotFoundException("Ticket " + ticketId + " does not exist.");
  }
}
