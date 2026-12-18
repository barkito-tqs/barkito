package pt.ua.tqs.barkito.reporting.models;

/**
 * The API requests a technical metric is about (US-32): ALL is every {@code /api/**} request;
 * FIND_BOATS is {@code GET /api/v1/docks/{dockId}/boats} (SLO1); TRIP_LOOP is the {@code POST}
 * reserve, unlock and end trip steps (SLO2, each step).
 */
public enum ApiScope {
  ALL,
  FIND_BOATS,
  TRIP_LOOP
}
