package pt.ua.tqs.barkito.maintenance.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import pt.ua.tqs.barkito.maintenance.models.FieldTechnician;

/** Reads and stores Field Technicians and the docks they cover (BR17, US-39). */
public interface FieldTechnicianRepository {

  FieldTechnician save(FieldTechnician technician);

  Optional<FieldTechnician> findById(UUID id);

  /** Every technician, ordered by name. */
  List<FieldTechnician> findAll();

  /** The technician who signs in with this token subject (US-22). */
  Optional<FieldTechnician> findByIdpSubject(String idpSubject);
}
