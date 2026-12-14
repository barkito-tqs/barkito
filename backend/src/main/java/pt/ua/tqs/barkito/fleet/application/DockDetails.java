package pt.ua.tqs.barkito.fleet.application;

import java.util.List;
import pt.ua.tqs.barkito.fleet.models.Berth;
import pt.ua.tqs.barkito.fleet.models.Dock;

/** A dock with its berths, ordered by number. */
public record DockDetails(Dock dock, List<Berth> berths) {

  public DockDetails {
    berths = List.copyOf(berths);
  }

  public long berthsInService() {
    return berths.stream().filter(Berth::inService).count();
  }

  /** How many boats can be moored at the dock at once: its limit, or fewer when berths failed. */
  public long usableBerths() {
    return Math.min(dock.berthLimit(), berthsInService());
  }
}
