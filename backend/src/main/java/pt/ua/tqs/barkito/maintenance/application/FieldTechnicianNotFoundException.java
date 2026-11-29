package pt.ua.tqs.barkito.maintenance.application;

/** The signed-in account is not registered as a Field Technician (US-22). */
public class FieldTechnicianNotFoundException extends RuntimeException {

  public FieldTechnicianNotFoundException() {
    super("Your account is not registered as a Field Technician.");
  }
}
