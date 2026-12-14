package pt.ua.tqs.barkito.gbfs.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.application.DockDetails;
import pt.ua.tqs.barkito.fleet.application.DockFreeBerths;
import pt.ua.tqs.barkito.fleet.application.DockService;
import pt.ua.tqs.barkito.fleet.models.Berth;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.models.Dock;
import pt.ua.tqs.barkito.fleet.models.TestDocks;
import pt.ua.tqs.barkito.rules.application.RulesService;
import pt.ua.tqs.barkito.rules.models.RulesOfUse;

@ExtendWith(MockitoExtension.class)
@Requirement("BRK-79")
class GbfsFeedServiceTest {

  private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
  private static final LocalDate DAY = LocalDate.of(2026, 12, 10);

  @Mock private DockService dockService;
  @Mock private BoatService boatService;
  @Mock private RulesService rulesService;

  private final List<Boat> boats = new ArrayList<>();
  private Dock oldMarket;
  private Dock fishQuay;

  @BeforeEach
  void twoDocks() {
    oldMarket = TestDocks.dock("Old Market");
    fishQuay = TestDocks.dock("Fish Quay");
    lenient()
        .when(dockService.findAll())
        .thenReturn(
            List.of(
                new DockDetails(fishQuay, List.of(Berth.create(fishQuay.id(), 1))),
                new DockDetails(
                    oldMarket,
                    List.of(
                        Berth.create(oldMarket.id(), 1),
                        Berth.create(oldMarket.id(), 2),
                        new Berth(UUID.randomUUID(), oldMarket.id(), 3, false)))));
    lenient()
        .when(dockService.freeBerthsPerDock())
        .thenReturn(List.of(new DockFreeBerths(fishQuay, 0), new DockFreeBerths(oldMarket, 1)));
    lenient().when(boatService.findAll()).thenReturn(boats);
    lenient().when(rulesService.current()).thenReturn(RulesOfUse.DEFAULT);
  }

  @Test
  void countsOnlyTheBookableBoatsMooredAtEachDock() {
    moored(BoatType.STANDARD, BoatState.AVAILABLE, 80, oldMarket.id());
    moored(BoatType.XL, BoatState.AVAILABLE, 50, oldMarket.id());
    moored(BoatType.STANDARD, BoatState.AVAILABLE, 20, oldMarket.id());
    moored(BoatType.STANDARD, BoatState.CHARGING, 80, oldMarket.id());
    moored(BoatType.STANDARD, BoatState.AVAILABLE, 80, null);
    boats.add(Boat.register("B-99", BoatType.XL, oldMarket.id()));

    StationAvailability station = stationOf(oldMarket);

    assertThat(station.availableBoats())
        .containsExactlyInAnyOrderEntriesOf(Map.of(BoatType.STANDARD, 1L, BoatType.XL, 1L));
    assertThat(station.totalAvailable()).isEqualTo(2);
    assertThat(station.capacity()).isEqualTo(2);
    assertThat(station.freeBerths()).isEqualTo(1);
  }

  @Test
  void aDockWithoutBoatsOrFreeBerthsIsStillListed() {
    StationAvailability station = stationOf(fishQuay);

    assertThat(station.availableBoats())
        .containsExactlyInAnyOrderEntriesOf(Map.of(BoatType.STANDARD, 0L, BoatType.XL, 0L));
    assertThat(station.freeBerths()).isZero();
    assertThat(station.capacity()).isEqualTo(1);
  }

  /** 2 of Old Market's 3 berths are in service; the capacity is the lower of that and the limit. */
  @ParameterizedTest
  @CsvSource({"1, 1", "3, 2"})
  @Requirement("BRK-69")
  void theCapacityIsTheBerthLimitOrTheBerthsInServiceWhicheverIsLower(int limit, long capacity) {
    oldMarket.setBerthLimit(limit, 3);

    assertThat(stationOf(oldMarket).capacity()).isEqualTo(capacity);
  }

  @Test
  void rentsOnlyWithinTheOperatingHours() {
    assertThat(serviceAt(LocalTime.of(10, 0)).isRenting()).isTrue();
    assertThat(serviceAt(LocalTime.of(22, 0)).isRenting()).isFalse();
    assertThat(serviceAt(LocalTime.of(7, 59)).isRenting()).isFalse();
  }

  private StationAvailability stationOf(Dock dock) {
    return serviceAt(LocalTime.NOON).stations().stream()
        .filter(station -> station.dock().equals(dock))
        .findFirst()
        .orElseThrow();
  }

  private GbfsFeedService serviceAt(LocalTime time) {
    Clock clock = Clock.fixed(DAY.atTime(time).atZone(LISBON).toInstant(), LISBON);
    return new GbfsFeedService(dockService, boatService, rulesService, clock);
  }

  private void moored(BoatType type, BoatState state, int battery, UUID dock) {
    BoatStatus reading = new BoatStatus(battery, dock, null, true, false, List.of());
    String code = "B-" + UUID.randomUUID().toString().substring(0, 4);
    boats.add(Boat.restore(UUID.randomUUID(), code, type, oldMarket.id(), state, reading));
  }
}
