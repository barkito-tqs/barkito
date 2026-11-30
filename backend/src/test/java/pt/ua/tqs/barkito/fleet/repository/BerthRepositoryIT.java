package pt.ua.tqs.barkito.fleet.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.testcontainers.context.ImportTestcontainers;
import org.springframework.dao.DataIntegrityViolationException;
import pt.ua.tqs.barkito.PostgresTestcontainer;
import pt.ua.tqs.barkito.fleet.models.Berth;
import pt.ua.tqs.barkito.fleet.models.Dock;
import pt.ua.tqs.barkito.fleet.models.TestDocks;

@DataJpaTest
@ImportTestcontainers(PostgresTestcontainer.class)
class BerthRepositoryIT {

  @Autowired private DockRepository docks;

  @Autowired private BerthRepository berths;

  private Dock aDock() {
    return docks.saveAndFlush(TestDocks.dock("Dock " + UUID.randomUUID()));
  }

  @Test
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
  void refusesTwoBerthsWithOneNumberInOneDock() {
    Dock dock = aDock();
    berths.saveAndFlush(Berth.create(dock.id(), 1));

    assertThatThrownBy(() -> berths.saveAndFlush(Berth.create(dock.id(), 1)))
        .isInstanceOf(DataIntegrityViolationException.class);
  }
}
