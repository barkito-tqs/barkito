package pt.ua.tqs.barkito.fleet.repository;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pt.ua.tqs.barkito.fleet.models.Dock;

public interface DockRepository extends JpaRepository<Dock, UUID> {

  /** Every dock, ordered by name. */
  List<Dock> findAllByOrderByNameAsc();

  /** Whether a dock already has this name, ignoring case. */
  boolean existsByNameIgnoreCase(String name);

  /**
   * The dock, locked until the transaction ends, so that additions of berths, changes of the berth
   * limit and boats being moored at it queue. Read the dock first through this method: one already
   * read in the transaction keeps its old berth limit.
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select d from Dock d where d.id = :id")
  Optional<Dock> findLockedById(@Param("id") UUID id);
}
