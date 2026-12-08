package pt.ua.tqs.barkito.fleet.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.testcontainers.context.ImportTestcontainers;
import org.springframework.dao.DataIntegrityViolationException;
import pt.ua.tqs.barkito.PostgresTestcontainer;
import pt.ua.tqs.barkito.fleet.models.Dock;
import pt.ua.tqs.barkito.fleet.models.TestDocks;

@DataJpaTest
@ImportTestcontainers(PostgresTestcontainer.class)
@Requirement("BRK-43")
class DockRepositoryIT {

  private static String unique() {
    return UUID.randomUUID().toString().substring(0, 8);
  }

  @Autowired private DockRepository docks;

  @Test
  void findsDocksOrderedByName() {
    String suffix = unique();
    docks.saveAndFlush(TestDocks.dock("Waterfront " + suffix));
    docks.saveAndFlush(TestDocks.dock("Arts District " + suffix));
    docks.saveAndFlush(TestDocks.dock("Old Market " + suffix));

    List<String> names = docks.findAllByOrderByNameAsc().stream().map(Dock::name).toList();

    assertThat(names.stream().filter(name -> name.endsWith(suffix)))
        .containsExactly("Arts District " + suffix, "Old Market " + suffix, "Waterfront " + suffix);
  }

  @Test
  void tellsWhetherANameExistsIgnoringCase() {
    String suffix = unique();
    docks.saveAndFlush(TestDocks.dock("Old Market " + suffix));

    assertThat(docks.existsByNameIgnoreCase("old MARKET " + suffix)).isTrue();
    assertThat(docks.existsByNameIgnoreCase("Old Marke " + suffix)).isFalse();
  }

  @Test
  void refusesASecondDockWithTheSameNameInAnotherCase() {
    String suffix = unique();
    docks.saveAndFlush(TestDocks.dock("Harbour " + suffix));

    assertThatThrownBy(() -> docks.saveAndFlush(TestDocks.dock("HARBOUR " + suffix)))
        .isInstanceOf(DataIntegrityViolationException.class);
  }
}
