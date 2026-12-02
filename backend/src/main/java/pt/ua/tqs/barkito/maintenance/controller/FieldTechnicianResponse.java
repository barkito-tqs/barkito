package pt.ua.tqs.barkito.maintenance.controller;

import java.util.UUID;
import pt.ua.tqs.barkito.maintenance.models.FieldTechnician;

/** A Field Technician and the dock they are in charge of (US-39). */
public record FieldTechnicianResponse(UUID id, String name, UUID assignedDockId) {

  static FieldTechnicianResponse from(FieldTechnician technician) {
    return new FieldTechnicianResponse(
        technician.id(), technician.name(), technician.assignedDockId());
  }
}
