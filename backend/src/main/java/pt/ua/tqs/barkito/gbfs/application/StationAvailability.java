package pt.ua.tqs.barkito.gbfs.application;

import java.util.Map;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.models.Dock;

/**
 * A dock as the GBFS feed shows it (US-37): how many boats it can hold at once, how many berths are
 * free (BR14) and how many bookable boats of each type are moored there, with every boat type
 * present.
 */
public record StationAvailability(
    Dock dock, long capacity, long freeBerths, Map<BoatType, Long> availableBoats) {

  public StationAvailability {
    availableBoats = Map.copyOf(availableBoats);
  }

  public long totalAvailable() {
    return availableBoats.values().stream().mapToLong(Long::longValue).sum();
  }
}
