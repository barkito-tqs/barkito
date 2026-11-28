package pt.ua.tqs.barkito.maintenance.repository;

import java.util.List;
import pt.ua.tqs.barkito.maintenance.models.FieldTechnician;

/** Reads and stores Field Technicians and the docks they cover (BR17, US-39). */
public interface FieldTechnicianRepository {

  FieldTechnician save(FieldTechnician technician);

  /** Every technician, ordered by name. */
  List<FieldTechnician> findAll();
}
