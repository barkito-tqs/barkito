package pt.ua.tqs.barkito.reporting.models;

import java.util.OptionalDouble;

/**
 * One technical metric figure (US-32). A null value is nothing to measure and a null bound is a
 * figure without an SLO. A figure meets its SLO only when strictly under its bound.
 */
public record TechnicalMetric(Double value, Double bound) {

  /** Whether the figure meets its SLO: null when the value or the bound is null. */
  public Boolean met() {
    if (value == null || bound == null) {
      return null;
    }
    return value < bound;
  }

  /** A figure from a present reading, multiplied by the factor that brings it to its unit. */
  public static TechnicalMetric of(OptionalDouble value, double factor, Double bound) {
    return new TechnicalMetric(value.isPresent() ? value.getAsDouble() * factor : null, bound);
  }
}
