package pt.ua.tqs.barkito.maintenance.application;

import java.util.UUID;

/**
 * The signed-in account is not registered as a Field Technician (US-22), or the operator named a
 * technician that does not exist (US-39).
 */
public class FieldTechnicianNotFoundException extends RuntimeException {

  public FieldTechnicianNotFoundException() {
    super("Your account is not registered as a Field Technician.");
  }

  public FieldTechnicianNotFoundException(UUID technicianId) {
    super("Field Technician " + technicianId + " does not exist.");
  }
}
