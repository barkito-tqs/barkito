package pt.ua.tqs.barkito.fleet.application;

import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.tqs.barkito.fleet.models.Berth;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.repository.BerthRepository;
import pt.ua.tqs.barkito.fleet.repository.BoatRepository;
import pt.ua.tqs.barkito.fleet.repository.DockRepository;

/** US-09: the boats an end user can book at a dock. */
@Service
@Transactional(readOnly = true)
public class AvailableBoatService {

  private final BoatRepository boats;
  private final BerthRepository berths;
  private final DockRepository docks;

  public AvailableBoatService(BoatRepository boats, BerthRepository berths, DockRepository docks) {
    this.boats = boats;
    this.berths = berths;
    this.docks = docks;
  }

  /**
   * The bookable boats moored at the dock (berth from the latest telemetry reading), of any type,
   * ordered by code.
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
    Set<UUID> berthsOfDock =
        berths.findByDockIdOrderByNumberAsc(dockId).stream()
            .map(Berth::id)
            .collect(Collectors.toSet());
    return boats.findAllByOrderByCodeAsc().stream()
        .filter(
            boat ->
                boat.status().map(BoatStatus::berthId).filter(berthsOfDock::contains).isPresent())
        .filter(Boat::isBookable)
        .filter(filter)
        .sorted(Comparator.comparing(Boat::code))
        .toList();
  }
}
