package pt.ua.tqs.barkito.fleet.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import pt.ua.tqs.barkito.fleet.models.Berth;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatTransitionRefusedException;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.models.Dock;
import pt.ua.tqs.barkito.fleet.models.TestDocks;
import pt.ua.tqs.barkito.fleet.repository.BerthRepository;
import pt.ua.tqs.barkito.fleet.repository.BoatRepository;
import pt.ua.tqs.barkito.fleet.repository.DockRepository;

@ExtendWith(MockitoExtension.class)
@Requirement("BRK-44")
class BoatServiceActivationTest {

  private static final int BATTERY_PERCENT = 80;

  private static final UUID DOCK = UUID.randomUUID();

  private static final Berth BERTH = new Berth(UUID.randomUUID(), DOCK, 1, true);

  @Mock private BoatRepository boats;

  @Mock private DockRepository docks;

  @Mock private BerthRepository berths;

  @Mock private ApplicationEventPublisher events;

  @InjectMocks private BoatService service;

  /** A dock that takes {@code berthLimit} boats and where {@code others} other boats are moored. */
  private void theDockTakes(int berthLimit, long others, Boat boat) {
    Dock dock = new Dock(DOCK, "Old Market", null, TestDocks.CANAL, berthLimit);
    when(docks.findLockedById(DOCK)).thenReturn(Optional.of(dock));
    lenient().when(boats.countOthersMooredAtDock(DOCK, boat.id())).thenReturn(others);
  }

  private static Boat boatIn(BoatState state, boolean pluggedIn) {
    BoatStatus status = new BoatStatus(BATTERY_PERCENT, DOCK, null, true, pluggedIn, List.of());
    return Boat.restore(
        UUID.randomUUID(), "B-16", BoatType.STANDARD, UUID.randomUUID(), state, status);
  }

  @Test
  void activatesTheBoatInTheChosenBerthAndSavesIt() {
    Boat boat = boatIn(BoatState.INACTIVE, true);
    when(boats.findById(boat.id())).thenReturn(Optional.of(boat));
    when(berths.findById(BERTH.id())).thenReturn(Optional.of(BERTH));
    theDockTakes(1, 0, boat);
    when(boats.saveAndFlush(any(Boat.class))).thenAnswer(call -> call.getArgument(0));

    Boat activated = service.activate(boat.id(), BERTH.id());

    assertThat(activated.state()).isEqualTo(BoatState.AVAILABLE);
    assertThat(activated.berthId()).contains(BERTH.id());
    verify(boats).saveAndFlush(activated);
  }

  /** A boat waiting for {@code action} at Old Market, not moored in any berth. */
  private Boat aBoatWaitingFor(String action, Berth berth) {
    Boat boat =
        boatIn(action.equals("activate") ? BoatState.INACTIVE : BoatState.RETURN_REQUIRED, true);
    when(boats.findById(boat.id())).thenReturn(Optional.of(boat));
    when(berths.findById(berth.id())).thenReturn(Optional.of(berth));
    return boat;
  }

  private Boat moor(String action, Boat boat, Berth berth) {
    return action.equals("activate")
        ? service.activate(boat.id(), berth.id())
        : service.moored(boat.id(), berth.id());
  }

  @ParameterizedTest
  @ValueSource(strings = {"activate", "moored"})
  @Requirement("BRK-69")
  void aDockAtItsBerthLimitTakesNoMoreBoats(String action) {
    Boat boat = aBoatWaitingFor(action, BERTH);
    theDockTakes(2, 2, boat);

    assertThatThrownBy(() -> moor(action, boat, BERTH))
        .isInstanceOf(BoatTransitionRefusedException.class)
        .hasMessage("Old Market is full: it takes no more boats.");
    verify(boats, never()).saveAndFlush(any());
  }

  @ParameterizedTest
  @ValueSource(strings = {"activate", "moored"})
  @Requirement("BRK-69")
  void aDockBelowItsBerthLimitTakesTheBoat(String action) {
    Boat boat = aBoatWaitingFor(action, BERTH);
    theDockTakes(2, 1, boat);
    when(boats.saveAndFlush(any(Boat.class))).thenAnswer(call -> call.getArgument(0));

    assertThat(moor(action, boat, BERTH).berthId()).contains(BERTH.id());
  }

  @ParameterizedTest
  @CsvSource({"activate, 0", "moored, 0", "activate, 2", "moored, 2"})
  @Requirement("BRK-69")
  void aBerthOutOfServiceIsRefusedWhateverTheBerthLimit(String action, long others) {
    Berth broken = new Berth(UUID.randomUUID(), DOCK, 2, false);
    Boat boat = aBoatWaitingFor(action, broken);
    theDockTakes(2, others, boat);

    assertThatThrownBy(() -> moor(action, boat, broken))
        .isInstanceOf(BoatTransitionRefusedException.class)
        .hasMessage("Berth 2 is out of service.");
    verify(boats, never()).saveAndFlush(any());
  }

  /** The boat is there already, so putting it back into service adds no boat to the dock. */
  @Test
  @Requirement("BRK-69")
  void aBoatAlreadyMooredAtAFullDockIsReactivated() {
    Boat boat = boatIn(BoatState.INACTIVE, true);
    boat.activate(BERTH);
    boat.deactivate();
    when(boats.findById(boat.id())).thenReturn(Optional.of(boat));
    when(berths.findById(BERTH.id())).thenReturn(Optional.of(BERTH));
    theDockTakes(1, 2, boat);
    when(boats.saveAndFlush(any(Boat.class))).thenAnswer(call -> call.getArgument(0));

    Boat reactivated = service.activate(boat.id(), BERTH.id());

    assertThat(reactivated.state()).isEqualTo(BoatState.AVAILABLE);
    assertThat(reactivated.berthId()).contains(BERTH.id());
  }

  /** BR19: another boat is already moored in the berth. */
  @Test
  void aBoatIsNotActivatedInABerthAnotherBoatIsMooredIn() {
    Boat boat = boatIn(BoatState.INACTIVE, true);
    when(boats.findById(boat.id())).thenReturn(Optional.of(boat));
    when(berths.findById(BERTH.id())).thenReturn(Optional.of(BERTH));
    theDockTakes(1, 0, boat);
    when(boats.existsByBerthIdAndIdNot(BERTH.id(), boat.id())).thenReturn(true);

    assertThatThrownBy(() -> service.activate(boat.id(), BERTH.id()))
        .isInstanceOf(BoatTransitionRefusedException.class)
        .hasMessageContaining("another boat");
    verify(boats, never()).saveAndFlush(any());
  }

  @Test
  void aBoatIsNotActivatedInABerthThatDoesNotExist() {
    Boat boat = boatIn(BoatState.INACTIVE, true);
    UUID unknown = UUID.randomUUID();
    when(boats.findById(boat.id())).thenReturn(Optional.of(boat));
    when(berths.findById(unknown)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.activate(boat.id(), unknown))
        .isInstanceOf(BerthNotFoundException.class)
        .hasMessageContaining(unknown.toString());
  }

  @Test
  void deactivatesTheBoatAndSavesIt() {
    Boat boat = boatIn(BoatState.AVAILABLE, true);
    when(boats.findById(boat.id())).thenReturn(Optional.of(boat));
    when(boats.saveAndFlush(any(Boat.class))).thenAnswer(call -> call.getArgument(0));

    Boat deactivated = service.deactivate(boat.id());

    assertThat(deactivated.state()).isEqualTo(BoatState.INACTIVE);
    verify(boats).saveAndFlush(deactivated);
  }

  @Test
  void aRefusedActivationSavesNothing() {
    Boat boat = boatIn(BoatState.INACTIVE, false);
    when(boats.findById(boat.id())).thenReturn(Optional.of(boat));
    when(berths.findById(BERTH.id())).thenReturn(Optional.of(BERTH));
    theDockTakes(1, 0, boat);

    assertThatThrownBy(() -> service.activate(boat.id(), BERTH.id()))
        .isInstanceOf(BoatTransitionRefusedException.class);
    verify(boats, never()).saveAndFlush(any());
  }

  @Test
  void aRefusedDeactivationSavesNothing() {
    Boat boat = boatIn(BoatState.IN_USE, true);
    when(boats.findById(boat.id())).thenReturn(Optional.of(boat));

    assertThatThrownBy(() -> service.deactivate(boat.id()))
        .isInstanceOf(BoatTransitionRefusedException.class);
    verify(boats, never()).saveAndFlush(any());
  }

  @Test
  void anUnknownBoatIsNotFound() {
    UUID id = UUID.randomUUID();
    when(boats.findById(id)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.activate(id, BERTH.id()))
        .isInstanceOf(BoatNotFoundException.class)
        .hasMessageContaining(id.toString());
    assertThatThrownBy(() -> service.deactivate(id)).isInstanceOf(BoatNotFoundException.class);
  }
}
