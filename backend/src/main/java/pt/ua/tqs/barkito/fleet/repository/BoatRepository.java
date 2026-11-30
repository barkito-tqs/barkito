package pt.ua.tqs.barkito.fleet.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import pt.ua.tqs.barkito.fleet.models.Boat;

/** Stores boats in PostgreSQL. */
public interface BoatRepository extends JpaRepository<Boat, UUID> {

  boolean existsByCode(String code);

  Optional<Boat> findByCode(String code);

  /** The operator's fleet list. */
  List<Boat> findAllByOrderByCodeAsc();
}
