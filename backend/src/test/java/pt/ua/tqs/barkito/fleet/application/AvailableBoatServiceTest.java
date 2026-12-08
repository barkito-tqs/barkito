package pt.ua.tqs.barkito.fleet.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.repository.BoatRepository;
import pt.ua.tqs.barkito.fleet.repository.DockRepository;

@ExtendWith(MockitoExtension.class)
@Requirement("BRK-46")
class AvailableBoatServiceTest {

  @Mock private BoatRepository boats;

  @Mock private DockRepository docks;

  private final List<Boat> storedBoats = new ArrayList<>();
  private AvailableBoatService service;

  private UUID oldMarket;
  private UUID fishQuay;

  /** The mocked repositories keep what the tests store, like the database does. */
  @BeforeEach
  void createDocks() {
    oldMarket = UUID.randomUUID();
    fishQuay = UUID.randomUUID();
    lenient()
        .when(docks.existsById(any()))
        .thenAnswer(
            call -> {
              UUID id = call.getArgument(0);
              return id.equals(oldMarket) || id.equals(fishQuay);
            });
    lenient()
        .when(boats.findAllByOrderByCodeAsc())
        .thenAnswer(call -> storedBoats.stream().sorted(Comparator.comparing(Boat::code)).toList());
    service = new AvailableBoatService(boats, docks);
  }

  @Test
  void listsOnlyTheBookableBoatsOfTheDockOrderedByCode() {
    moored("B-03", BoatType.STANDARD, BoatState.AVAILABLE, 80, oldMarket);
    moored("B-01", BoatType.XL, BoatState.AVAILABLE, 30, oldMarket);
    moored("B-02", BoatType.STANDARD, BoatState.AVAILABLE, 29, oldMarket);
    moored("B-04", BoatType.STANDARD, BoatState.CHARGING, 80, oldMarket);
    moored("B-05", BoatType.STANDARD, BoatState.AVAILABLE, 80, fishQuay);

    assertThat(service.findAvailableAt(oldMarket))
        .extracting(Boat::code)
        .containsExactly("B-01", "B-03");
  }

  @Test
  void filtersByType() {
    moored("B-01", BoatType.STANDARD, BoatState.AVAILABLE, 80, oldMarket);
    moored("B-02", BoatType.XL, BoatState.AVAILABLE, 80, oldMarket);

    assertThat(service.findAvailableAt(oldMarket, BoatType.XL))
        .extracting(Boat::code)
        .containsExactly("B-02");
  }

  @Test
  void ignoresBoatsOnTheCanal() {
    BoatStatus onTheCanal = new BoatStatus(80, null, null, false, false, List.of());
    storedBoats.add(
        Boat.restore(
            UUID.randomUUID(), "B-01", BoatType.XL, oldMarket, BoatState.AVAILABLE, onTheCanal));

    assertThat(service.findAvailableAt(oldMarket)).isEmpty();
  }

  @Test
  void aDockWithNoAvailableBoatsGivesAnEmptyList() {
    moored("B-01", BoatType.STANDARD, BoatState.CHARGING, 20, fishQuay);

    assertThat(service.findAvailableAt(fishQuay)).isEmpty();
  }

  @Test
  void anUnknownDockIsRefused() {
    UUID unknown = UUID.randomUUID();

    assertThatThrownBy(() -> service.findAvailableAt(unknown))
        .isInstanceOf(DockNotFoundException.class);
  }

  @Test
  void theResultIsAnImmutableList() {
    List<Boat> found = service.findAvailableAt(oldMarket);

    assertThatThrownBy(found::clear).isInstanceOf(UnsupportedOperationException.class);
  }

  private void moored(String code, BoatType type, BoatState state, int battery, UUID dock) {
    BoatStatus reading = new BoatStatus(battery, dock, null, true, false, List.of());
    storedBoats.add(Boat.restore(UUID.randomUUID(), code, type, dock, state, reading));
  }
}
