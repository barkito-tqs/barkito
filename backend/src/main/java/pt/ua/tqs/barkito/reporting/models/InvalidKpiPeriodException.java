package pt.ua.tqs.barkito.reporting.models;

/** The period of the KPIs is outside the limits (US-31). */
public class InvalidKpiPeriodException extends RuntimeException {

  public InvalidKpiPeriodException(String message) {
    super(message);
  }
}
