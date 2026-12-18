package pt.ua.tqs.barkito.reporting.models;

/** The metrics store cannot answer (US-32). */
public class MetricsUnavailableException extends RuntimeException {

  public MetricsUnavailableException(String message) {
    super(message);
  }

  public MetricsUnavailableException(String message, Throwable cause) {
    super(message, cause);
  }
}
