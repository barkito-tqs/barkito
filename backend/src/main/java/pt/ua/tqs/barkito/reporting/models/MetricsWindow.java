package pt.ua.tqs.barkito.reporting.models;

/** The fixed windows the technical metrics cover, each also a valid PromQL range (US-32). */
public enum MetricsWindow {
  LAST_HOUR("1h"),
  LAST_DAY("24h"),
  LAST_WEEK("7d");

  private final String code;

  MetricsWindow(String code) {
    this.code = code;
  }

  /** The PromQL range of the window. */
  public String code() {
    return code;
  }

  /** The window of a code; throws {@link InvalidMetricsWindowException} for any other. */
  public static MetricsWindow fromCode(String code) {
    for (MetricsWindow window : values()) {
      if (window.code.equals(code)) {
        return window;
      }
    }
    throw new InvalidMetricsWindowException("The window must be 1h, 24h or 7d.");
  }
}
