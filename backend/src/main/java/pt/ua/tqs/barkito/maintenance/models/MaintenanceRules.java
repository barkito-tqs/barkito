package pt.ua.tqs.barkito.maintenance.models;

/**
 * The rule parameters maintenance takes from configuration: the maximum of open tickets per
 * technician, set by the operator (BR17). The SLA deadlines (BR18) are set by the client manager
 * and stored (US-28), and the operating hours the SLA clock counts in are part of the rules of use
 * (US-26).
 */
public record MaintenanceRules(int maxOpenTicketsPerTechnician) {

  /**
   * BR17: the specification leaves the maximum of open tickets to the operator; 5 is the team's
   * default.
   */
  public static final int DEFAULT_MAX_OPEN_TICKETS_PER_TECHNICIAN = 5;

  public static final MaintenanceRules DEFAULT =
      new MaintenanceRules(DEFAULT_MAX_OPEN_TICKETS_PER_TECHNICIAN);

  public MaintenanceRules {
    if (maxOpenTicketsPerTechnician < 1) {
      throw new IllegalArgumentException(
          "A technician must be able to hold at least one open ticket");
    }
  }
}
