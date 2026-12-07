package pt.ua.tqs.barkito.trips.models;

/**
 * BR12: the warnings an end user gets about the maximum duration of their trip: {@link
 * #APPROACHING} {@link TripRules#WARNING_BEFORE_MAX} before it, and {@link #LIMIT_REACHED} when it
 * is reached.
 */
public enum OvertimeWarning {
  APPROACHING,
  LIMIT_REACHED
}
