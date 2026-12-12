package pt.ua.tqs.barkito.gbfs.application;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.application.DockFreeBerths;
import pt.ua.tqs.barkito.fleet.application.DockService;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.rules.application.RulesService;
import pt.ua.tqs.barkito.rules.models.OperatingHours;

/**
 * US-37: what the public GBFS feed tells about the fleet. It lives apart from the fleet because it
 * also reads the rules of use, and the rules module already depends on the fleet.
 */
@Service
@Transactional(readOnly = true)
public class GbfsFeedService {

  private final DockService docks;
  private final BoatService boats;
  private final RulesService rules;
  private final Clock clock;

  public GbfsFeedService(DockService docks, BoatService boats, RulesService rules, Clock clock) {
    this.docks = docks;
    this.boats = boats;
    this.rules = rules;
    this.clock = clock;
  }

  /**
   * Every dock, ordered by name, with its bookable boats: the boats whose latest reading puts them
   * at the dock, as in US-09.
   */
  public List<StationAvailability> stations() {
    Map<UUID, Map<BoatType, Long>> bookable =
        boats.findAll().stream()
            .filter(Boat::isBookable)
            .filter(boat -> boat.status().map(BoatStatus::dockId).isPresent())
            .collect(
                Collectors.groupingBy(
                    boat -> boat.status().orElseThrow().dockId(),
                    Collectors.groupingBy(Boat::type, Collectors.counting())));
    Map<UUID, Long> free =
        docks.freeBerthsPerDock().stream()
            .collect(Collectors.toMap(entry -> entry.dock().id(), DockFreeBerths::freeBerths));
    return docks.findAll().stream()
        .map(
            details ->
                new StationAvailability(
                    details.dock(),
                    details.berthsInService(),
                    free.getOrDefault(details.dock().id(), 0L),
                    everyType(bookable.getOrDefault(details.dock().id(), Map.of()))))
        .toList();
  }

  /** BR6: whether boats can be rented now. */
  public boolean isRenting() {
    return operatingHours().isOpenAt(LocalTime.now(clock));
  }

  public OperatingHours operatingHours() {
    return rules.current().operatingHours();
  }

  public Instant now() {
    return clock.instant();
  }

  /** The zone of Ria Nova, in which the operating hours are set. */
  public ZoneId zone() {
    return clock.getZone();
  }

  private static Map<BoatType, Long> everyType(Map<BoatType, Long> counts) {
    return Arrays.stream(BoatType.values())
        .collect(Collectors.toMap(Function.identity(), type -> counts.getOrDefault(type, 0L)));
  }
}
