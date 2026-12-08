package pt.ua.tqs.barkito.alerts.port;

import pt.ua.tqs.barkito.alerts.models.DashboardChanged;
import pt.ua.tqs.barkito.alerts.models.OperatorAlert;

/** Pushes alerts to the people signed in to the web UI. */
public interface AlertChannel {

  /** Sends the alert to every operator who is signed in; nobody signed in, nobody gets it. */
  void toOperators(OperatorAlert alert);

  /** US-30: tells every operator who is signed in that the dashboard changed. */
  void dashboardChanged(DashboardChanged change);
}
