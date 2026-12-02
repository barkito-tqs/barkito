package pt.ua.tqs.barkito.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.context.ImportTestcontainers;
import pt.ua.tqs.barkito.PostgresTestcontainer;
import pt.ua.tqs.barkito.fleet.models.Berth;
import pt.ua.tqs.barkito.fleet.models.Dock;
import pt.ua.tqs.barkito.fleet.repository.BerthRepository;
import pt.ua.tqs.barkito.fleet.repository.DockRepository;

/** The dev profile is the default, so the application has already seeded the docks at startup. */
@SpringBootTest
@ImportTestcontainers(PostgresTestcontainer.class)
class DevDockSeederIT {

  private static final UUID STATION = UUID.fromString("d0c0a000-0000-4000-8000-000000000004");

  private static final Set<UUID> SEEDED =
      DevDockSeeder.DOCKS.stream()
          .map(seed -> UUID.fromString(seed.id()))
          .collect(Collectors.toSet());

  @Autowired private DevDockSeeder seeder;

  @Autowired private DockRepository docks;

  @Autowired private BerthRepository berths;

  private List<Dock> seededDocks() {
    return docks.findAllByOrderByNameAsc().stream()
        .filter(dock -> SEEDED.contains(dock.id()))
        .toList();
  }

  @Test
  void seedsTheSixDocksOfTheWebUi() {
    seeder.run(null);

    assertThat(seededDocks())
        .extracting(Dock::name)
        .containsExactly(
            "Arts District", "Old Market", "Salt Quay", "Station", "University", "Waterfront");
  }

  @Test
  void keepsTheBerthsInServiceOfEachDock() {
    seeder.run(null);

    assertThat(berths.findByDockIdOrderByNumberAsc(STATION))
        .extracting(Berth::number)
        .containsExactly(1, 2, 3, 4, 5, 6);
    assertThat(berths.findByDockIdOrderByNumberAsc(STATION))
        .filteredOn(Berth::inService)
        .hasSize(5);
  }

  @Test
  void everySeededDockRespectsTheBerthLimits() {
    assertThat(DevDockSeeder.DOCKS).allMatch(seed -> Dock.allowsBerthCount(seed.berths()));
  }

  @Test
  void runningTwiceSeedsOnce() {
    seeder.run(null);
    seeder.run(null);

    assertThat(seededDocks()).hasSize(6);
    assertThat(berths.findByDockIdOrderByNumberAsc(STATION)).hasSize(6);
  }
}
