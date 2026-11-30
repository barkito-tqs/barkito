package pt.ua.tqs.barkito.maintenance.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import pt.ua.tqs.barkito.maintenance.models.FieldTechnician;

/** Reads and stores Field Technicians and the docks they cover (BR17, US-39). */
public interface FieldTechnicianRepository extends JpaRepository<FieldTechnician, UUID> {

  /** Every technician, ordered by name. */
  List<FieldTechnician> findAllByOrderByNameAsc();

  /** The technician who signs in with this token subject (US-22). */
  Optional<FieldTechnician> findByIdpSubject(String idpSubject);
}
