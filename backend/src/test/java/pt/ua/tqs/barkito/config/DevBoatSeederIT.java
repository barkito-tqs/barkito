package pt.ua.tqs.barkito.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.context.ImportTestcontainers;
import pt.ua.tqs.barkito.PostgresTestcontainer;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.models.Berth;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.repository.BerthRepository;

/**
 * The dev profile is the default, so the application has already seeded the docks and the boats
 * {@code BK-001} to {@code BK-018} at startup; the tests look at those boats only, because other
 * tests add boats to the same database.
 */
@SpringBootTest
@ImportTestcontainers(PostgresTestcontainer.class)
class DevBoatSeederIT {

  private static final UUID ARTS_DISTRICT = UUID.fromString("d0c0a000-0000-4000-8000-000000000006");

  @Autowired private DevBoatSeeder seeder;

  @Autowired private BoatService boats;

  @Autowired private BerthRepository berthRepository;

  private List<Boat> seededBoats() {
    return boats.findAll().stream().filter(boat -> boat.code().matches("BK-0\\d\\d")).toList();
  }

  @Test
  void seedsTwoStandardAndOneXlBoatAtEveryDock() {
    seeder.run(null);

    assertThat(seededBoats()).hasSize(18);
    Map<UUID, Long> perDock =
        seededBoats().stream()
            .collect(Collectors.groupingBy(Boat::homeDockId, Collectors.counting()));
    assertThat(perDock).hasSize(6).allSatisfy((dock, count) -> assertThat(count).isEqualTo(3));
    assertThat(seededBoats()).filteredOn(boat -> boat.type() == BoatType.XL).hasSize(6);
  }

  @Test
  void everySeededBoatCanBeReserved() {
    seeder.run(null);

    assertThat(seededBoats()).allMatch(Boat::isBookable);
  }

  @Test
  void everyBoatReportsBeingAtItsHomeDock() {
    seeder.run(null);

    assertThat(seededBoats())
        .allMatch(boat -> boat.homeDockId().equals(boat.status().orElseThrow().dockId()));
  }

  @Test
  void everyBoatIsMooredInItsOwnBerthInService() {
    seeder.run(null);

    var inService =
        berthRepository.findByDockIdOrderByNumberAsc(ARTS_DISTRICT).stream()
            .filter(berth -> berth.inService())
            .collect(Collectors.toMap(Berth::id, Function.identity()));
    var berthsUsed =
        seededBoats().stream()
            .filter(boat -> boat.homeDockId().equals(ARTS_DISTRICT))
            .map(boat -> boat.berthId().orElseThrow())
            .toList();
    assertThat(berthsUsed).doesNotHaveDuplicates().allMatch(inService::containsKey);
  }

  @Test
  void runningTwiceSeedsOnce() {
    seeder.run(null);
    seeder.run(null);

    assertThat(seededBoats()).hasSize(18);
  }
}
