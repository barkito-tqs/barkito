package pt.ua.tqs.barkito.fleet.application;

import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.tqs.barkito.fleet.models.Berth;
import pt.ua.tqs.barkito.fleet.models.Dock;
import pt.ua.tqs.barkito.fleet.repository.BerthRepository;
import pt.ua.tqs.barkito.fleet.repository.BoatRepository;
import pt.ua.tqs.barkito.fleet.repository.DockRepository;

/**
 * US-27: the client manager sets how many boats each dock takes, so that crowded docks do not fill
 * up (BR14). The limit closes no berth in particular and never changes whether one is in service.
 */
@Service
public class BerthLimitService {

  private final DockRepository docks;
  private final BerthRepository berths;
  private final BoatRepository boats;

  public BerthLimitService(DockRepository docks, BerthRepository berths, BoatRepository boats) {
    this.docks = docks;
    this.berths = berths;
    this.boats = boats;
  }

  /** Every dock with its berth limit and boats, ordered by name. */
  @Transactional(readOnly = true)
  public List<DockBerths> findAll() {
    return docks.findAllByOrderByNameAsc().stream().map(this::describe).toList();
  }

  /**
   * Sets the berth limit of a dock, from 0 (closed) to its physical berths. Boats already moored
   * stay, even above the new limit. The dock is locked first, so a boat being moored meanwhile and
   * the new limit do not miss each other.
   */
  @Transactional
  public DockBerths change(UUID dockId, int limit) {
    Dock dock = docks.findLockedById(dockId).orElseThrow(() -> new DockNotFoundException(dockId));
    dock.setBerthLimit(limit, berths.findByDockIdOrderByNumberAsc(dockId).size());
    return describe(dock);
  }

  private DockBerths describe(Dock dock) {
    List<Berth> all = berths.findByDockIdOrderByNumberAsc(dock.id());
    long moored = boats.countMooredAtDock(dock.id());
    long placesLeft = Math.max(0, dock.berthLimit() - moored);
    long free = Math.min(placesLeft, berths.findFreeByDockId(dock.id()).size());
    return new DockBerths(new DockDetails(dock, all), moored, free);
  }
}
