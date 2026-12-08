package pt.ua.tqs.barkito.fleet.application;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.repository.BoatRepository;
import pt.ua.tqs.barkito.fleet.repository.DockRepository;

/** US-09: the boats an end user can book at a dock. */
@Service
@Transactional(readOnly = true)
public class AvailableBoatService {

  private final BoatRepository boats;
  private final DockRepository docks;

  public AvailableBoatService(BoatRepository boats, DockRepository docks) {
    this.boats = boats;
    this.docks = docks;
  }

  /**
   * The bookable boats moored at the dock (the dock from the latest telemetry reading), of any
   * type, ordered by code.
   */
  public List<Boat> findAvailableAt(UUID dockId) {
    return findAvailableAt(dockId, boat -> true);
  }

  /** The bookable boats of one type moored at the dock, ordered by code. */
  public List<Boat> findAvailableAt(UUID dockId, BoatType type) {
    return findAvailableAt(dockId, boat -> boat.type() == type);
  }

  private List<Boat> findAvailableAt(UUID dockId, Predicate<Boat> filter) {
    if (!docks.existsById(dockId)) {
      throw new DockNotFoundException(dockId);
    }
    return boats.findAllByOrderByCodeAsc().stream()
        .filter(boat -> boat.status().map(BoatStatus::dockId).filter(dockId::equals).isPresent())
        .filter(Boat::isBookable)
        .filter(filter)
        .sorted(Comparator.comparing(Boat::code))
        .toList();
  }
}
