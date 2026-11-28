package pt.ua.tqs.barkito.fleet.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import pt.ua.tqs.barkito.fleet.models.Boat;

/** Stores boats; the in-memory implementation is replaced by Spring Data JPA in BRK-413. */
public interface BoatRepository {

  Boat save(Boat boat);

  boolean existsByCode(String code);

  Optional<Boat> findById(UUID id);

  Optional<Boat> findByCode(String code);

  List<Boat> findAll();
}
