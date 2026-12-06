package pt.ua.tqs.barkito.alerts.models;

/** What changed on the operator dashboard (US-30), so the web UI reloads only that part. */
public enum DashboardChange {
  /** A boat changed state or reported a telemetry reading. */
  FLEET,
  /** A ticket was opened, assigned, reassigned or closed. */
  TICKETS
}
