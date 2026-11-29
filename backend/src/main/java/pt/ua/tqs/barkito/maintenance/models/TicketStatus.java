package pt.ua.tqs.barkito.maintenance.models;

/** A ticket stays OPEN until its Field Technician closes it (US-22). */
public enum TicketStatus {
  OPEN,
  CLOSED
}
