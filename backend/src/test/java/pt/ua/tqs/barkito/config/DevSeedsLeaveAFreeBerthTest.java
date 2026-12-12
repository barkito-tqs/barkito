package pt.ua.tqs.barkito.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * A trip ends only in a free berth (BR14), and the simulator sails an unlocked boat to any other
 * dock. So every seeded dock starts with more berths in service than boats, or a trip that reaches
 * a full dock could never end (BRK-1440).
 */
class DevSeedsLeaveAFreeBerthTest {

  @Test
  void everySeededDockStartsWithAFreeBerth() {
    int boatsPerDock = DevBoatSeeder.TYPES_PER_DOCK.size();

    assertThat(DevDockSeeder.DOCKS)
        .allSatisfy(
            dock -> assertThat(dock.inService()).as(dock.name()).isGreaterThan(boatsPerDock));
  }
}
