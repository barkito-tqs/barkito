package pt.ua.tqs.barkito.fleet.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.testcontainers.context.ImportTestcontainers;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import pt.ua.tqs.barkito.PostgresTestcontainer;
import pt.ua.tqs.barkito.fleet.models.Berth;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.models.Dock;
import pt.ua.tqs.barkito.fleet.models.Position;
import pt.ua.tqs.barkito.fleet.models.TestDocks;

@DataJpaTest
@ImportTestcontainers(PostgresTestcontainer.class)
class BoatRepositoryIT {

  @Autowired private BoatRepository boats;

  @Autowired private DockRepository docks;

  @Autowired private BerthRepository berths;

  @Autowired private EntityManager entityManager;

  @Autowired private PlatformTransactionManager transactionManager;

  private Dock dock;

  private Dock aDock() {
    return docks.saveAndFlush(TestDocks.dock("Dock " + UUID.randomUUID()));
  }

  private static String code() {
    return "B-" + UUID.randomUUID().toString().substring(0, 6);
  }

  private Boat aBoat(String code) {
    if (dock == null) {
      dock = aDock();
    }
    return Boat.register(code, BoatType.STANDARD, dock.id());
  }

  private Boat reload(UUID id) {
    entityManager.flush();
    entityManager.clear();
    return boats.findById(id).orElseThrow();
  }

  @Test
  @Requirement("BRK-42")
  void findsBoatsOrderedByCode() {
    String suffix = UUID.randomUUID().toString().substring(0, 5);
    boats.saveAndFlush(aBoat("B2-" + suffix));
    boats.saveAndFlush(aBoat("B1-" + suffix));

    List<String> codes = boats.findAllByOrderByCodeAsc().stream().map(Boat::code).toList();

    assertThat(codes.stream().filter(code -> code.endsWith(suffix)))
        .containsExactly("B1-" + suffix, "B2-" + suffix);
  }

  @Test
  @Requirement("BRK-42")
  void findsByCodeAndTellsWhetherACodeExists() {
    String code = code();
    Boat boat = boats.saveAndFlush(aBoat(code));

    assertThat(boats.findByCode(code)).contains(boat);
    assertThat(boats.existsByCode(code)).isTrue();
    assertThat(boats.existsByCode(code())).isFalse();
    assertThat(boats.findByCode(code())).isEmpty();
  }

  @Test
  @Requirement("BRK-52")
  void findsABoatByItsUnlockCode() {
    Boat boat = boats.saveAndFlush(aBoat(code()));

    assertThat(reload(boat.id()).unlockCode()).isEqualTo(boat.unlockCode());
    assertThat(boats.findByUnlockCode(boat.unlockCode())).contains(boat);
  }

  @Test
  @Requirement("BRK-52")
  void twoBoatsCannotShareAnUnlockCode() {
    Boat first = boats.saveAndFlush(aBoat(code()));
    Boat second =
        Boat.restore(
            UUID.randomUUID(),
            code(),
            BoatType.STANDARD,
            first.homeDockId(),
            BoatState.INACTIVE,
            null,
            first.unlockCode());

    assertThatThrownBy(() -> boats.saveAndFlush(second))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  @Requirement("BRK-45")
  void storesTheLatestReadingAndReadsItBack() {
    BoatStatus reading =
        new BoatStatus(
            55,
            UUID.randomUUID(),
            new Position(40.641817, -8.66465),
            true,
            true,
            List.of("ENGINE, overheating", "HULL"));
    Boat boat = aBoat(code());
    boat.applyStatus(reading);
    boats.saveAndFlush(boat);

    Boat reloaded = reload(boat.id());

    assertThat(reloaded.status()).contains(reading);
    assertThat(reloaded.status().orElseThrow().faults())
        .containsExactly("ENGINE, overheating", "HULL");
  }

  @Test
  @Requirement("BRK-45")
  void aBoatWithNoReadingHasNoStatus() {
    Boat boat = boats.saveAndFlush(aBoat(code()));

    assertThat(reload(boat.id()).status()).isEmpty();
  }

  @Test
  @Requirement("BRK-45")
  void storesAReadingWithAnUnknownDock() {
    UUID unknownDock = UUID.randomUUID();
    BoatStatus reading = new BoatStatus(80, unknownDock, null, true, false, List.of());
    Boat boat = aBoat(code());
    boat.applyStatus(reading);
    boats.saveAndFlush(boat);

    assertThat(reload(boat.id()).status()).contains(reading);
  }

  @Test
  @Requirement("BRK-45")
  void twoBoatsMayReportTheSameDock() {
    BoatStatus reading = new BoatStatus(80, aDock().id(), null, true, true, List.of());
    Boat first = aBoat(code());
    first.applyStatus(reading);
    Boat second = aBoat(code());
    second.applyStatus(reading);
    boats.saveAndFlush(first);
    boats.saveAndFlush(second);

    assertThat(reload(first.id()).status()).contains(reading);
    assertThat(reload(second.id()).status()).contains(reading);
  }

  @Test
  @Transactional(propagation = NOT_SUPPORTED)
  void aStaleCopyOfABoatIsRefused() {
    TransactionTemplate transaction = new TransactionTemplate(transactionManager);
    Boat stored = transaction.execute(status -> boats.saveAndFlush(aBoat(code())));
    UUID id = stored.id();

    Boat first = transaction.execute(status -> boats.findById(id).orElseThrow());
    Boat second = transaction.execute(status -> boats.findById(id).orElseThrow());
    first.applyStatus(new BoatStatus(50, null, null, true, false, List.of()));
    second.applyStatus(new BoatStatus(60, null, null, true, false, List.of()));
    transaction.executeWithoutResult(status -> boats.saveAndFlush(first));

    assertThatThrownBy(() -> transaction.executeWithoutResult(status -> boats.saveAndFlush(second)))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);
  }

  @Test
  void aNewBoatIsInsertedWithVersionZero() {
    Boat boat = boats.saveAndFlush(aBoat(code()));

    assertThat(reload(boat.id()).version()).isZero();
  }

  /** A boat that ended its trip in the berth. */
  private Boat mooredIn(Berth berth) {
    BoatStatus atTheDock = new BoatStatus(80, berth.dockId(), null, true, true, List.of());
    Boat boat =
        Boat.restore(
            UUID.randomUUID(),
            code(),
            BoatType.STANDARD,
            berth.dockId(),
            BoatState.IN_USE,
            atTheDock);
    boat.endTrip(berth.id(), false);
    return boat;
  }

  private Berth aBerth() {
    return berths.saveAndFlush(Berth.create(aDock().id(), 1));
  }

  @Test
  @Requirement("BRK-44")
  void storesTheBerthABoatIsMooredIn() {
    Berth berth = aBerth();
    Boat boat = boats.saveAndFlush(mooredIn(berth));

    assertThat(reload(boat.id()).berthId()).contains(berth.id());
  }

  @Test
  @Requirement("BRK-53")
  void aBerthIsTakenByAnotherBoatMooredInIt() {
    Berth berth = aBerth();
    boats.saveAndFlush(mooredIn(berth));

    assertThat(boats.existsByBerthIdAndIdNot(berth.id(), UUID.randomUUID())).isTrue();
  }

  @Test
  @Requirement("BRK-53")
  void aBerthIsNotTakenByTheBoatMooredInIt() {
    Berth berth = aBerth();
    Boat boat = boats.saveAndFlush(mooredIn(berth));

    assertThat(boats.existsByBerthIdAndIdNot(berth.id(), boat.id())).isFalse();
  }

  @Test
  @Requirement("BRK-53")
  void twoBoatsCannotBeMooredInOneBerth() {
    Berth berth = aBerth();
    boats.saveAndFlush(mooredIn(berth));

    assertThatThrownBy(() -> boats.saveAndFlush(mooredIn(berth)))
        .isInstanceOf(DataIntegrityViolationException.class);
  }
}
