package pt.ua.tqs.barkito.fleet.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.groups.Tuple.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import pt.ua.tqs.barkito.fleet.models.Berth;
import pt.ua.tqs.barkito.fleet.models.Dock;
import pt.ua.tqs.barkito.fleet.models.InvalidBerthCountException;
import pt.ua.tqs.barkito.fleet.models.Position;
import pt.ua.tqs.barkito.fleet.models.TestDocks;
import pt.ua.tqs.barkito.fleet.repository.BerthRepository;
import pt.ua.tqs.barkito.fleet.repository.DockRepository;
import pt.ua.tqs.barkito.fleet.repository.FreeBerthCount;

/** US-04: registering docks and berths. */
@ExtendWith(MockitoExtension.class)
@Requirement("BRK-43")
class DockServiceTest {

  private static final Position LOCATION = new Position(40.641817, -8.66465);

  @Mock private DockRepository docks;

  @Mock private BerthRepository berths;

  private final Map<UUID, Dock> storedDocks = new LinkedHashMap<>();
  private final List<Berth> storedBerths = new ArrayList<>();
  private DockService service;

  /** The mocked repositories keep what is saved, like the database does. */
  @BeforeEach
  void repositoriesThatRememberWhatIsSaved() {
    lenient()
        .when(docks.saveAndFlush(any(Dock.class)))
        .thenAnswer(
            call -> {
              Dock dock = call.getArgument(0);
              storedDocks.put(dock.id(), dock);
              return dock;
            });
    lenient()
        .when(docks.findById(any()))
        .thenAnswer(call -> Optional.ofNullable(storedDocks.get(call.<UUID>getArgument(0))));
    lenient()
        .when(docks.findLockedById(any()))
        .thenAnswer(call -> Optional.ofNullable(storedDocks.get(call.<UUID>getArgument(0))));
    lenient()
        .when(docks.existsByNameIgnoreCase(anyString()))
        .thenAnswer(
            call ->
                storedDocks.values().stream()
                    .anyMatch(dock -> dock.name().equalsIgnoreCase(call.<String>getArgument(0))));
    lenient()
        .when(docks.findAllByOrderByNameAsc())
        .thenAnswer(
            call ->
                storedDocks.values().stream().sorted(Comparator.comparing(Dock::name)).toList());
    lenient()
        .when(berths.save(any(Berth.class)))
        .thenAnswer(
            call -> {
              Berth berth = call.getArgument(0);
              storedBerths.removeIf(stored -> stored.id().equals(berth.id()));
              storedBerths.add(berth);
              return berth;
            });
    lenient()
        .when(berths.findById(any()))
        .thenAnswer(
            call ->
                storedBerths.stream()
                    .filter(berth -> berth.id().equals(call.<UUID>getArgument(0)))
                    .findFirst());
    lenient()
        .when(berths.findByDockIdOrderByNumberAsc(any()))
        .thenAnswer(
            call ->
                storedBerths.stream()
                    .filter(berth -> berth.dockId().equals(call.<UUID>getArgument(0)))
                    .sorted(Comparator.comparingInt(Berth::number))
                    .toList());
    service = new DockService(docks, berths);
  }

  private DockDetails register(String name, int berthCount) {
    return service.register(name, "Mercado", LOCATION, berthCount);
  }

  @Test
  void registersADockWithItsBerthsNumberedFrom1AndInService() {
    DockDetails details = register("Old Market", 4);

    assertThat(details.dock().name()).isEqualTo("Old Market");
    assertThat(details.dock().position()).isEqualTo(LOCATION);
    assertThat(details.berths()).extracting(Berth::number).containsExactly(1, 2, 3, 4);
    assertThat(details.berths()).allMatch(Berth::inService);
    assertThat(storedDocks).containsKey(details.dock().id());
    assertThat(berths.findByDockIdOrderByNumberAsc(details.dock().id())).hasSize(4);
  }

  @ParameterizedTest
  @ValueSource(ints = {1, 10})
  void acceptsFrom1To10Berths(int berthCount) {
    assertThat(register("Old Market", berthCount).berths()).hasSize(berthCount);
  }

  @ParameterizedTest
  @ValueSource(ints = {0, 11, -1})
  void refusesFewerThan1OrMoreThan10Berths(int berthCount) {
    assertThatThrownBy(() -> register("Old Market", berthCount))
        .isInstanceOf(InvalidBerthCountException.class);
    assertThat(storedDocks).isEmpty();
  }

  @Test
  void refusesANameAlreadyTakenIgnoringCaseAndSurroundingSpaces() {
    register("Old Market", 4);

    assertThatThrownBy(() -> register("  old MARKET ", 2))
        .isInstanceOf(DuplicateDockNameException.class)
        .hasMessage("A dock named old MARKET is already registered.");
    assertThat(storedDocks).hasSize(1);
  }

  @Test
  void aNameTakenMeanwhileIsADuplicate() {
    when(docks.saveAndFlush(any(Dock.class))).thenThrow(new DataIntegrityViolationException("x"));

    assertThatThrownBy(() -> register("Old Market", 4))
        .isInstanceOf(DuplicateDockNameException.class)
        .hasMessage("A dock named Old Market is already registered.");
    assertThat(storedBerths).isEmpty();
  }

  @Test
  @Requirement("BRK-321")
  void addsBerthsThatContinueTheNumberingInService() {
    UUID dock = register("Old Market", 4).dock().id();

    DockDetails details = service.addBerths(dock, 2);

    assertThat(details.berths()).extracting(Berth::number).containsExactly(1, 2, 3, 4, 5, 6);
    assertThat(details.berths()).allMatch(Berth::inService);
  }

  @Test
  @Requirement("BRK-69")
  void aNewDockTakesAsManyBoatsAsItHasBerths() {
    assertThat(register("Old Market", 4).dock().berthLimit()).isEqualTo(4);
  }

  /** The operator's new berths add to the number the client manager set. */
  @Test
  @Requirement("BRK-69")
  void addedBerthsRaiseTheBerthLimitByTheSameNumber() {
    Dock dock = register("Old Market", 5).dock();
    dock.setBerthLimit(3, 5);

    assertThat(service.addBerths(dock.id(), 2).dock().berthLimit()).isEqualTo(5);
  }

  @Test
  @Requirement("BRK-321")
  void acceptsBerthsUpTo10InTotal() {
    UUID dock = register("Old Market", 9).dock().id();

    assertThat(service.addBerths(dock, 1).berths()).hasSize(10);
  }

  @Test
  @Requirement("BRK-321")
  void refusesBerthsBeyond10InTotal() {
    UUID dock = register("Old Market", 9).dock().id();

    assertThatThrownBy(() -> service.addBerths(dock, 2))
        .isInstanceOf(InvalidBerthCountException.class)
        .hasMessage("Old Market has 9 berths; adding 2 would exceed the maximum of 10.");
    assertThat(berths.findByDockIdOrderByNumberAsc(dock)).hasSize(9);
  }

  @ParameterizedTest
  @ValueSource(ints = {0, -1})
  @Requirement("BRK-321")
  void refusesAddingFewerThan1Berth(int count) {
    UUID dock = register("Old Market", 4).dock().id();

    assertThatThrownBy(() -> service.addBerths(dock, count))
        .isInstanceOf(InvalidBerthCountException.class);
  }

  @Test
  @Requirement("BRK-321")
  void refusesAddingBerthsToADockThatDoesNotExist() {
    UUID unknown = UUID.randomUUID();

    assertThatThrownBy(() -> service.addBerths(unknown, 1))
        .isInstanceOf(DockNotFoundException.class);
  }

  @Test
  void findsADockWithItsBerths() {
    UUID dock = register("Old Market", 3).dock().id();

    assertThat(service.findById(dock))
        .hasValueSatisfying(details -> assertThat(details.berths()).hasSize(3));
    assertThat(service.findById(UUID.randomUUID())).isEmpty();
  }

  @Test
  void listsTheDocksByNameWithTheirBerths() {
    register("Waterfront", 2);
    register("Arts District", 1);

    assertThat(service.findAll())
        .extracting(details -> details.dock().name(), details -> details.berths().size())
        .containsExactly(tuple("Arts District", 1), tuple("Waterfront", 2));
  }

  @Test
  @Requirement("BRK-53")
  void listsEveryDockWithItsFreeBerthsAndZeroWhenNoneIsFree() {
    Dock full = docks.saveAndFlush(Dock.register("Fish Quay", "Aveiro", LOCATION, Dock.MAX_BERTHS));
    Dock open =
        docks.saveAndFlush(Dock.register("Old Market", "Aveiro", LOCATION, Dock.MAX_BERTHS));
    when(berths.countFreeBerthsPerDock()).thenReturn(List.of(new FreeBerthCount(open.id(), 2)));

    assertThat(service.freeBerthsPerDock())
        .extracting(DockFreeBerths::dock, DockFreeBerths::freeBerths)
        .containsExactly(tuple(full, 0L), tuple(open, 2L));
  }

  @Test
  @Requirement("BRK-53")
  void theNearestDockWithAFreeBerthSkipsACloserFullDock() {
    Position boat = new Position(40.6365, -8.6430);
    Dock closeButFull =
        docks.saveAndFlush(Dock.register("Fish Quay", "Aveiro", boat, Dock.MAX_BERTHS));
    Dock farther =
        docks.saveAndFlush(Dock.register("Old Market", "Aveiro", LOCATION, Dock.MAX_BERTHS));
    when(berths.countFreeBerthsPerDock()).thenReturn(List.of(new FreeBerthCount(farther.id(), 1)));

    NearestDock nearest = service.nearestDockWithFreeBerth(boat).orElseThrow();

    assertThat(nearest.dock()).isEqualTo(farther);
    assertThat(nearest.freeBerths()).isEqualTo(1);
    assertThat(nearest.distanceMetres()).isEqualTo(boat.distanceInMetresTo(LOCATION));
    assertThat(closeButFull.position()).isEqualTo(boat);
  }

  @Test
  @Requirement("BRK-53")
  void thereIsNoNearestDockWhenNoBerthIsFree() {
    docks.saveAndFlush(Dock.register("Old Market", "Aveiro", LOCATION, Dock.MAX_BERTHS));
    when(berths.countFreeBerthsPerDock()).thenReturn(List.of());

    assertThat(service.nearestDockWithFreeBerth(LOCATION)).isEmpty();
  }

  @Test
  @Requirement("BRK-49")
  void theNearestDockMayBeFull() {
    Position boat = new Position(40.6365, -8.6430);
    Dock closeButFull =
        docks.saveAndFlush(Dock.register("Fish Quay", "Aveiro", boat, Dock.MAX_BERTHS));
    docks.saveAndFlush(Dock.register("Old Market", "Aveiro", LOCATION, Dock.MAX_BERTHS));
    when(berths.countFreeBerthsPerDock()).thenReturn(List.of());

    NearestDock nearest = service.nearestDock(boat).orElseThrow();

    assertThat(nearest.dock()).isEqualTo(closeButFull);
    assertThat(nearest.freeBerths()).isZero();
  }

  @Test
  @Requirement("BRK-49")
  void noDocksNoNearestDock() {
    when(berths.countFreeBerthsPerDock()).thenReturn(List.of());

    assertThat(service.nearestDock(LOCATION)).isEmpty();
  }

  @Test
  @Requirement("BRK-71")
  void findsTheDockOfABerth() {
    UUID dock = UUID.randomUUID();
    Berth berth = Berth.create(dock, 3);
    when(berths.findById(berth.id())).thenReturn(Optional.of(berth));

    assertThat(service.dockOfBerth(berth.id())).contains(dock);
  }

  @Test
  @Requirement("BRK-71")
  void anUnknownBerthHasNoDock() {
    UUID unknown = UUID.randomUUID();
    when(berths.findById(unknown)).thenReturn(Optional.empty());

    assertThat(service.dockOfBerth(unknown)).isEmpty();
  }

  @Test
  @Requirement("BRK-71")
  void findsTheDocksOfSeveralBerthsAtOnce() {
    UUID dock = UUID.randomUUID();
    Berth first = Berth.create(dock, 1);
    Berth second = Berth.create(dock, 2);
    when(berths.findAllById(List.of(first.id(), second.id()))).thenReturn(List.of(first, second));

    assertThat(service.docksOfBerths(List.of(first.id(), second.id())))
        .containsOnly(Map.entry(first.id(), dock), Map.entry(second.id(), dock));
  }

  @Test
  @Requirement("BRK-71")
  void namesSeveralDocksAtOnce() {
    Dock oldMarket = TestDocks.dock("Old Market");
    when(docks.findAllById(List.of(oldMarket.id()))).thenReturn(List.of(oldMarket));

    assertThat(service.dockNames(List.of(oldMarket.id())))
        .containsOnly(Map.entry(oldMarket.id(), "Old Market"));
  }

  /** US-41: a failed berth, for example with a broken charger, is out of service until fixed. */
  @Test
  @Requirement("BRK-3003")
  void anOperatorPutsABerthOutOfServiceAndBack() {
    DockDetails dock = register("Old Market", 2);
    UUID second = dock.berths().get(1).id();

    DockDetails out = service.setBerthInService(dock.dock().id(), second, false);
    DockDetails unchanged = service.setBerthInService(dock.dock().id(), second, false);

    assertThat(out.berths()).extracting(Berth::inService).containsExactly(true, false);
    assertThat(out.berthsInService()).isEqualTo(1);
    assertThat(unchanged.berthsInService()).isEqualTo(1);
    assertThat(service.setBerthInService(dock.dock().id(), second, true).berthsInService())
        .isEqualTo(2);
  }

  @Test
  @Requirement("BRK-3003")
  void aBerthOfAnotherDockIsNotFound() {
    DockDetails oldMarket = register("Old Market", 1);
    DockDetails fishQuay = register("Fish Quay", 1);
    UUID fishQuayBerth = fishQuay.berths().get(0).id();

    assertThatThrownBy(() -> service.setBerthInService(oldMarket.dock().id(), fishQuayBerth, false))
        .isInstanceOf(BerthNotFoundException.class);
    assertThatThrownBy(() -> service.setBerthInService(UUID.randomUUID(), fishQuayBerth, false))
        .isInstanceOf(DockNotFoundException.class);
    assertThat(fishQuay.berths().get(0).inService()).isTrue();
  }
}
