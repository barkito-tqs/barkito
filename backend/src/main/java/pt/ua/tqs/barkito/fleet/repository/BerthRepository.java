package pt.ua.tqs.barkito.fleet.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import pt.ua.tqs.barkito.fleet.models.Berth;

/** Reads and stores the berths of the docks (registered with the dock in US-04, BRK-43). */
public interface BerthRepository {

  Berth save(Berth berth);

  Optional<Berth> findById(UUID id);

  /** The berths of a dock, ordered by number. */
  List<Berth> findByDockId(UUID dockId);
}
