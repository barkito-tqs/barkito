package pt.ua.tqs.barkito.fleet.models;

/** US-06: why the operator retired a boat. */
public enum RetirementReason {
  /** It cannot be repaired. */
  IRREPARABLE,
  LOST,
  SUNK,
  STOLEN
}
