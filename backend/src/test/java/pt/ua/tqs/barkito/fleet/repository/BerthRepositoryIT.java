package pt.ua.tqs.barkito.fleet.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.testcontainers.context.ImportTestcontainers;
import org.springframework.dao.DataIntegrityViolationException;
import pt.ua.tqs.barkito.PostgresTestcontainer;
import pt.ua.tqs.barkito.fleet.models.Berth;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.models.Dock;
import pt.ua.tqs.barkito.fleet.models.TestDocks;

@DataJpaTest
@ImportTestcontainers(PostgresTestcontainer.class)
@Requirement("BRK-53")
class BerthRepositoryIT {

  private static final int FULL_BATTERY = 100;

  @Autowired private DockRepository docks;

  @Autowired private BerthRepository berths;

  @Autowired private BoatRepository boats;

  private Dock aDock() {
    return docks.saveAndFlush(TestDocks.dock("Dock " + UUID.randomUUID()));
  }

  @Test
  @Requirement("BRK-43")
  void findsTheBerthsOfADockOrderedByNumber() {
    Dock dock = aDock();
    Dock other = aDock();
    Berth second = berths.saveAndFlush(Berth.create(dock.id(), 2));
    Berth first = berths.saveAndFlush(Berth.create(dock.id(), 1));
    berths.saveAndFlush(Berth.create(other.id(), 1));

    assertThat(berths.findById(second.id())).contains(second);
    assertThat(berths.findByDockIdOrderByNumberAsc(dock.id())).containsExactly(first, second);
  }

  @Test
  void countsTheBerthsInServiceWithNoBoatMooredInThem() {
    Dock dock = aDock();
    Berth taken = berths.saveAndFlush(Berth.create(dock.id(), 1));
    berths.saveAndFlush(Berth.create(dock.id(), 2));
    berths.saveAndFlush(Berth.create(dock.id(), 3));
    Berth outOfService = berths.saveAndFlush(new Berth(UUID.randomUUID(), dock.id(), 4, false));
    mooredIn(dock, taken);
    mooredIn(dock, outOfService);

    assertThat(berths.countFreeBerthsPerDock())
        .filteredOn(count -> count.dockId().equals(dock.id()))
        .extracting(FreeBerthCount::freeBerths)
        .containsExactly(2L);
  }

  @Test
  void listsTheFreeBerthsOfOneDockByNumber() {
    Dock dock = aDock();
    Berth third = berths.saveAndFlush(Berth.create(dock.id(), 3));
    Berth taken = berths.saveAndFlush(Berth.create(dock.id(), 1));
    Berth second = berths.saveAndFlush(Berth.create(dock.id(), 2));
    berths.saveAndFlush(new Berth(UUID.randomUUID(), dock.id(), 4, false));
    berths.saveAndFlush(Berth.create(aDock().id(), 1));
    mooredIn(dock, taken);

    assertThat(berths.findFreeByDockId(dock.id())).containsExactly(second, third);
  }

  @Test
  void leavesOutADockWithNoFreeBerth() {
    Dock dock = aDock();
    mooredIn(dock, berths.saveAndFlush(Berth.create(dock.id(), 1)));

    assertThat(berths.countFreeBerthsPerDock())
        .noneMatch(count -> count.dockId().equals(dock.id()));
  }

  private Dock aDockThatTakes(int berthLimit) {
    return docks.saveAndFlush(TestDocks.dock("Dock " + UUID.randomUUID(), berthLimit));
  }

  private List<Long> freeBerthsOf(Dock dock) {
    return berths.countFreeBerthsPerDock().stream()
        .filter(count -> count.dockId().equals(dock.id()))
        .map(FreeBerthCount::freeBerths)
        .toList();
  }

  @Test
  @Requirement("BRK-69")
  void theBerthLimitCapsTheFreeBerths() {
    Dock dock = aDockThatTakes(2);
    mooredIn(dock, berths.saveAndFlush(Berth.create(dock.id(), 1)));
    Berth second = berths.saveAndFlush(Berth.create(dock.id(), 2));
    Berth third = berths.saveAndFlush(Berth.create(dock.id(), 3));

    assertThat(freeBerthsOf(dock)).containsExactly(1L);
    assertThat(berths.findFreeByDockId(dock.id())).containsExactly(second, third);
  }

  /** A limit of 1 is below the 2 boats already moored: the dock is full, never below zero. */
  @ParameterizedTest
  @ValueSource(ints = {2, 1})
  @Requirement("BRK-69")
  void aDockAtOrAboveItsBerthLimitHasNoFreeBerth(int berthLimit) {
    Dock dock = aDockThatTakes(berthLimit);
    mooredIn(dock, berths.saveAndFlush(Berth.create(dock.id(), 1)));
    mooredIn(dock, berths.saveAndFlush(Berth.create(dock.id(), 2)));
    berths.saveAndFlush(Berth.create(dock.id(), 3));

    assertThat(freeBerthsOf(dock)).isEmpty();
    assertThat(berths.findFreeByDockId(dock.id())).isEmpty();
  }

  @Test
  @Requirement("BRK-69")
  void aBerthOutOfServiceIsNeverFreeBelowTheBerthLimit() {
    Dock dock = aDockThatTakes(3);
    Berth first = berths.saveAndFlush(Berth.create(dock.id(), 1));
    Berth second = berths.saveAndFlush(Berth.create(dock.id(), 2));
    berths.saveAndFlush(new Berth(UUID.randomUUID(), dock.id(), 3, false));

    assertThat(freeBerthsOf(dock)).containsExactly(2L);
    assertThat(berths.findFreeByDockId(dock.id())).containsExactly(first, second);
  }

  private void mooredIn(Dock dock, Berth berth) {
    BoatStatus reading = new BoatStatus(FULL_BATTERY, dock.id(), null, true, true, List.of());
    Boat boat =
        Boat.restore(
            UUID.randomUUID(),
            "B-" + UUID.randomUUID().toString().substring(0, 8),
            BoatType.STANDARD,
            dock.id(),
            BoatState.IN_USE,
            reading);
    boat.endTrip(berth.id(), false);
    boats.saveAndFlush(boat);
  }

  @Test
  @Requirement("BRK-43")
  void refusesTwoBerthsWithOneNumberInOneDock() {
    Dock dock = aDock();
    berths.saveAndFlush(Berth.create(dock.id(), 1));

    assertThatThrownBy(() -> berths.saveAndFlush(Berth.create(dock.id(), 1)))
        .isInstanceOf(DataIntegrityViolationException.class);
  }
}
