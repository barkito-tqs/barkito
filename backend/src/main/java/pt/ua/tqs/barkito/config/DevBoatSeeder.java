package pt.ua.tqs.barkito.config;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.application.DockService;
import pt.ua.tqs.barkito.fleet.models.Berth;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatType;

/**
 * Development data: bookable boats at the docks seeded by {@link DevDockSeeder}, so an end user can
 * reserve one (US-10). Each boat goes the real way through the fleet: it is registered, a telemetry
 * reading puts it at its dock, locked and plugged in with {@link #BATTERY_PERCENT} % battery, and
 * it is activated in a free berth of that dock, which leaves it AVAILABLE (BR5, BR19).
 */
@Component
@Profile({"dev", "demo"})
@Order(DevDockSeeder.ORDER + 1)
public class DevBoatSeeder implements ApplicationRunner {

  /** The boat types seeded at every dock, one boat each. */
  static final List<BoatType> TYPES_PER_DOCK =
      List.of(BoatType.STANDARD, BoatType.STANDARD, BoatType.XL);

  /** Well above the 30 % a boat needs to be bookable (BR5). */
  static final int BATTERY_PERCENT = 80;

  private final BoatService boats;
  private final DockService docks;

  public DevBoatSeeder(BoatService boats, DockService docks) {
    this.boats = boats;
    this.docks = docks;
  }

  @Override
  public void run(ApplicationArguments args) {
    Set<String> existing = boats.findAll().stream().map(Boat::code).collect(Collectors.toSet());
    int number = 0;
    for (DevDockSeeder.SeedDock seed : DevDockSeeder.DOCKS) {
      UUID dockId = UUID.fromString(seed.id());
      List<Berth> free =
          docks.findById(dockId).orElseThrow().berths().stream().filter(Berth::inService).toList();
      for (int i = 0; i < TYPES_PER_DOCK.size(); i++) {
        String code = codeOf(++number);
        if (!existing.contains(code)) {
          seed(code, TYPES_PER_DOCK.get(i), dockId, free.get(i));
        }
      }
    }
  }

  /** The code of the n-th seeded boat, counting from 1. */
  static String codeOf(int number) {
    return "BK-%03d".formatted(number);
  }

  private void seed(String code, BoatType type, UUID dockId, Berth berth) {
    Boat boat = boats.register(code, type, dockId);
    boats.recordStatus(code, new BoatStatus(BATTERY_PERCENT, dockId, null, true, true, List.of()));
    boats.activate(boat.id(), berth.id());
  }
}
