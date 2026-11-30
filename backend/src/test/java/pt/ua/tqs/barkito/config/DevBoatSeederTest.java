package pt.ua.tqs.barkito.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.application.DockService;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.repository.InMemoryBerthRepository;
import pt.ua.tqs.barkito.fleet.repository.InMemoryBoatRepository;
import pt.ua.tqs.barkito.fleet.repository.InMemoryDockRepository;

class DevBoatSeederTest {

  private static final UUID ARTS_DISTRICT = UUID.fromString("d0c0a000-0000-4000-8000-000000000006");

  private final InMemoryDockRepository dockRepository = new InMemoryDockRepository();
  private final InMemoryBerthRepository berthRepository = new InMemoryBerthRepository();
  private final BoatService boats =
      new BoatService(new InMemoryBoatRepository(), dockRepository, event -> {});
  private final DevBoatSeeder seeder =
      new DevBoatSeeder(boats, new DockService(dockRepository, berthRepository));

  @BeforeEach
  void theDocksAreSeeded() {
    new DevDockSeeder(dockRepository, berthRepository).run(null);
  }

  @Test
  void seedsTwoStandardAndOneXlBoatAtEveryDock() {
    seeder.run(null);

    assertThat(boats.findAll()).hasSize(18);
    Map<UUID, Long> perDock =
        boats.findAll().stream()
            .collect(Collectors.groupingBy(Boat::homeDockId, Collectors.counting()));
    assertThat(perDock).hasSize(6).allSatisfy((dock, count) -> assertThat(count).isEqualTo(3));
    assertThat(boats.findAll()).filteredOn(boat -> boat.type() == BoatType.XL).hasSize(6);
  }

  @Test
  void everySeededBoatCanBeReserved() {
    seeder.run(null);

    assertThat(boats.findAll()).allMatch(Boat::isBookable);
  }

  @Test
  void everyBoatIsMooredInItsOwnBerthInService() {
    seeder.run(null);

    var inService =
        berthRepository.findByDockId(ARTS_DISTRICT).stream()
            .filter(berth -> berth.inService())
            .collect(Collectors.toMap(berth -> berth.id(), Function.identity()));
    var berthsUsed =
        boats.findAll().stream()
            .filter(boat -> boat.homeDockId().equals(ARTS_DISTRICT))
            .map(boat -> boat.status().orElseThrow().berthId())
            .toList();
    assertThat(berthsUsed).doesNotHaveDuplicates().allMatch(inService::containsKey);
  }

  @Test
  void runningTwiceSeedsOnce() {
    seeder.run(null);
    seeder.run(null);

    assertThat(boats.findAll()).hasSize(18);
  }
}
