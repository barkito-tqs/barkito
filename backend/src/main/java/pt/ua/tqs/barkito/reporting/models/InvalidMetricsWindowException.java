package pt.ua.tqs.barkito.reporting.models;

/** The requested metrics window is not one of 1h, 24h or 7d (US-32). */
public class InvalidMetricsWindowException extends RuntimeException {

  public InvalidMetricsWindowException(String message) {
    super(message);
  }
}
