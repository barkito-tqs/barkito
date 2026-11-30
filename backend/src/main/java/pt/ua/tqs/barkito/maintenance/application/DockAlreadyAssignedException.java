package pt.ua.tqs.barkito.maintenance.application;

/** A dock has at most one Field Technician (BR17, US-39). */
public class DockAlreadyAssignedException extends RuntimeException {

  public DockAlreadyAssignedException(String dockName, String technicianName) {
    super(
        dockName
            + " already has a Field Technician: "
            + technicianName
            + ". Move them to another dock first.");
  }
}
