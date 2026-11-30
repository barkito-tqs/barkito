package pt.ua.tqs.barkito.fleet.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import pt.ua.tqs.barkito.fleet.models.Berth;

public interface BerthRepository extends JpaRepository<Berth, UUID> {

  /** The berths of a dock, ordered by number. */
  List<Berth> findByDockIdOrderByNumberAsc(UUID dockId);
}
