package pt.ua.tqs.barkito.alerts.models;

/** What an alert is about, so a screen can react to it (for example, reload the tickets). */
public enum AlertType {
  /** A ticket missed its SLA deadline (BR18, US-24). */
  TICKET_OVERDUE,
  /** A boat on a trip is at 10 % battery or less, or low with no free berth anywhere (BR7). */
  LOW_BATTERY
}
