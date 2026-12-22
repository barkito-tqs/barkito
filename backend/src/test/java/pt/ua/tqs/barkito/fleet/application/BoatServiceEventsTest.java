package pt.ua.tqs.barkito.fleet.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import pt.ua.tqs.barkito.fleet.models.Berth;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStateChanged;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatStatusRecorded;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.models.Dock;
import pt.ua.tqs.barkito.fleet.models.TestDocks;
import pt.ua.tqs.barkito.fleet.repository.BerthRepository;
import pt.ua.tqs.barkito.fleet.repository.BoatRepository;
import pt.ua.tqs.barkito.fleet.repository.DockRepository;

/** Every change of a boat's state is published for the other modules (Product Spec 4.3). */
@ExtendWith(MockitoExtension.class)
@Requirement("BRK-72")
class BoatServiceEventsTest {

  private static final int BATTERY_PERCENT = 80;

  private static final UUID DOCK = UUID.randomUUID();

  private static final Berth BERTH = new Berth(UUID.randomUUID(), DOCK, 1, true);

  @Mock private BoatRepository boats;

  @Mock private DockRepository docks;

  @Mock private BerthRepository berths;

  @Mock private ApplicationEventPublisher events;

  @InjectMocks private BoatService service;

  private static BoatStatus reading(List<String> faults) {
    return new BoatStatus(BATTERY_PERCENT, DOCK, null, true, true, faults);
  }

  private static Boat boatIn(BoatState state) {
    return Boat.restore(
        UUID.randomUUID(), "B-07", BoatType.STANDARD, UUID.randomUUID(), state, reading(List.of()));
  }

  @BeforeEach
  void saveReturnsTheBoat() {
    when(boats.saveAndFlush(any(Boat.class))).thenAnswer(call -> call.getArgument(0));
  }

  @Test
  void aFaultReportedByTelemetryPublishesTheNewState() {
    when(boats.findByCode("B-07")).thenReturn(Optional.of(boatIn(BoatState.AVAILABLE)));

    service.recordStatus("B-07", reading(List.of("MOTOR_OVERHEAT")));

    assertThat(published())
        .filteredOn(BoatStateChanged.class::isInstance)
        .map(BoatStateChanged.class::cast)
        .singleElement()
        .satisfies(
            change -> {
              assertThat(change.boat().state()).isEqualTo(BoatState.REPAIR_REQUIRED);
              assertThat(change.previousState()).isEqualTo(BoatState.AVAILABLE);
            });
  }

  /** US-30: the reading is still published, so the operator dashboard shows its battery level. */
  @Test
  void aReadingThatKeepsTheStatePublishesOnlyTheReading() {
    when(boats.findByCode("B-07")).thenReturn(Optional.of(boatIn(BoatState.AVAILABLE)));

    service.recordStatus("B-07", reading(List.of()));

    assertThat(published()).singleElement().isInstanceOf(BoatStatusRecorded.class);
  }

  /** Transition 21 (BR16): an IN_USE boat that runs out of battery on the canal needs a tow. */
  @Test
  @Requirement("BRK-64")
  void aBoatThatRunsOutOfBatteryOnTheCanalPublishesTowRequired() {
    when(boats.findByCode("B-07")).thenReturn(Optional.of(boatIn(BoatState.IN_USE)));

    service.recordStatus("B-07", new BoatStatus(0, null, null, false, false, List.of()));

    List<Object> events = published();
    assertThat(events)
        .filteredOn(BoatStateChanged.class::isInstance)
        .map(BoatStateChanged.class::cast)
        .singleElement()
        .satisfies(
            change -> {
              assertThat(change.boat().state()).isEqualTo(BoatState.TOW_REQUIRED);
              assertThat(change.previousState()).isEqualTo(BoatState.IN_USE);
            });
    assertThat(events)
        .anySatisfy(event -> assertThat(event).isInstanceOf(BoatStatusRecorded.class));
  }

  /** Every event the service published, in order. */
  private List<Object> published() {
    ArgumentCaptor<Object> event = ArgumentCaptor.forClass(Object.class);
    verify(events, atLeastOnce()).publishEvent(event.capture());
    return event.getAllValues();
  }

  @Test
  void activatingAndDeactivatingPublishTheirChanges() {
    Boat inactive = boatIn(BoatState.INACTIVE);
    when(boats.findById(inactive.id())).thenReturn(Optional.of(inactive));
    when(berths.findById(BERTH.id())).thenReturn(Optional.of(BERTH));
    Dock dock = new Dock(BERTH.dockId(), "Old Market", null, TestDocks.CANAL, 1);
    when(docks.findLockedById(dock.id())).thenReturn(Optional.of(dock));
    Boat available = service.activate(inactive.id(), BERTH.id());
    when(boats.findById(inactive.id())).thenReturn(Optional.of(available));

    service.deactivate(inactive.id());

    ArgumentCaptor<BoatStateChanged> event = ArgumentCaptor.forClass(BoatStateChanged.class);
    verify(events, times(2)).publishEvent(event.capture());
    assertThat(event.getAllValues())
        .extracting(BoatStateChanged::previousState)
        .containsExactly(BoatState.INACTIVE, BoatState.AVAILABLE);
  }

  @Test
  void theTechnicianTransitionsPublishTheirChanges() {
    Boat waitingForCharge = boatIn(BoatState.CHARGE_REQUIRED);
    Boat waitingForRepair = boatIn(BoatState.REPAIR_REQUIRED);
    when(boats.findById(waitingForCharge.id())).thenReturn(Optional.of(waitingForCharge));
    when(boats.findById(waitingForRepair.id())).thenReturn(Optional.of(waitingForRepair));

    assertThat(service.pluggedInByTechnician(waitingForCharge.id()).state())
        .isEqualTo(BoatState.AVAILABLE);
    assertThat(service.repaired(waitingForRepair.id()).state()).isEqualTo(BoatState.AVAILABLE);

    ArgumentCaptor<BoatStateChanged> event = ArgumentCaptor.forClass(BoatStateChanged.class);
    verify(events, times(2)).publishEvent(event.capture());
    assertThat(event.getAllValues())
        .extracting(BoatStateChanged::previousState)
        .containsExactly(BoatState.CHARGE_REQUIRED, BoatState.REPAIR_REQUIRED);
  }

  @Test
  void endingATripPublishesTheStateTheBoatLeavesItIn() {
    Boat inUse = boatIn(BoatState.IN_USE);
    when(boats.findById(inUse.id())).thenReturn(Optional.of(inUse));

    assertThat(service.endTrip(inUse.id(), BERTH.id(), false).state())
        .isEqualTo(BoatState.AVAILABLE);

    ArgumentCaptor<BoatStateChanged> event = ArgumentCaptor.forClass(BoatStateChanged.class);
    verify(events).publishEvent(event.capture());
    assertThat(event.getValue().previousState()).isEqualTo(BoatState.IN_USE);
  }
}
