package pt.ua.tqs.barkito.maintenance.repository;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import pt.ua.tqs.barkito.maintenance.models.FieldTechnician;

/** Reads and stores Field Technicians and the dock each is in charge of (BR17, US-39). */
public interface FieldTechnicianRepository extends JpaRepository<FieldTechnician, UUID> {

  /** Every technician, ordered by name. */
  List<FieldTechnician> findAllByOrderByNameAsc();

  /**
   * Every technician, each locked until the transaction ends (BR17). Choosing the technician for a
   * ticket counts their open tickets; the lock keeps two tickets from being given the same
   * technician on the same count, which could put them over the maximum. The order is fixed, so two
   * transactions lock the rows in the same order and cannot deadlock.
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select t from FieldTechnician t order by t.name, t.id")
  List<FieldTechnician> findAllLockedForAssignment();

  /** The technician in charge of this dock, if it has one (BR17, US-39). */
  Optional<FieldTechnician> findByAssignedDockId(UUID dockId);

  /** The technician who signs in with this token subject (US-22). */
  Optional<FieldTechnician> findByIdpSubject(String idpSubject);
}
