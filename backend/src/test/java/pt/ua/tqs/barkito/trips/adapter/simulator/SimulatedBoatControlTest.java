package pt.ua.tqs.barkito.trips.adapter.simulator;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SimulatedBoatControlTest {

  private final SimulatedBoatControl control = new SimulatedBoatControl();

  @Test
  void aLockedBoatIsLockedUntilItIsUnlocked() {
    control.lock("BK-T01");
    assertThat(control.isLocked("BK-T01")).isTrue();

    control.unlock("BK-T01");
    assertThat(control.isLocked("BK-T01")).isFalse();
  }
}
