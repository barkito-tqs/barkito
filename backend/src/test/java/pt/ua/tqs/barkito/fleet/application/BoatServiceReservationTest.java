package pt.ua.tqs.barkito.fleet.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStateChanged;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatTransitionRefusedException;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.repository.BoatRepository;
import pt.ua.tqs.barkito.fleet.repository.DockRepository;

@ExtendWith(MockitoExtension.class)
@Requirement("BRK-50")
class BoatServiceReservationTest {

  @Mock private BoatRepository boats;

  @Mock private DockRepository docks;

  @Mock private ApplicationEventPublisher events;

  @InjectMocks private BoatService service;

  private static Boat boatIn(BoatState state, int batteryPercent) {
    BoatStatus status =
        new BoatStatus(batteryPercent, UUID.randomUUID(), null, true, false, List.of());
    return Boat.restore(
        UUID.randomUUID(), "B-16", BoatType.STANDARD, UUID.randomUUID(), state, status);
  }

  @Test
  void reservesABookableBoatSavesItAndPublishesTheChange() {
    Boat boat = boatIn(BoatState.AVAILABLE, 80);
    when(boats.findById(boat.id())).thenReturn(Optional.of(boat));
    when(boats.saveAndFlush(any(Boat.class))).thenAnswer(call -> call.getArgument(0));

    Boat reserved = service.reserve(boat.id());

    assertThat(reserved.state()).isEqualTo(BoatState.RESERVED);
    verify(boats).saveAndFlush(reserved);
    verify(events).publishEvent(new BoatStateChanged(reserved, BoatState.AVAILABLE));
  }

  @Test
  void aReservationThatLosesTheRaceIsNotBookable() {
    Boat boat = boatIn(BoatState.AVAILABLE, 80);
    when(boats.findById(boat.id())).thenReturn(Optional.of(boat));
    when(boats.saveAndFlush(any(Boat.class)))
        .thenThrow(new ObjectOptimisticLockingFailureException(Boat.class, boat.id()));

    assertThatThrownBy(() -> service.reserve(boat.id()))
        .isInstanceOf(BoatTransitionRefusedException.class)
        .hasMessage("B-16 is not available to reserve; pick another boat.");
    verify(events, never()).publishEvent(any());
  }

  @Test
  void aRefusedReservationSavesNothing() {
    Boat boat = boatIn(BoatState.AVAILABLE, 29);
    when(boats.findById(boat.id())).thenReturn(Optional.of(boat));

    assertThatThrownBy(() -> service.reserve(boat.id()))
        .isInstanceOf(BoatTransitionRefusedException.class);
    verify(boats, never()).saveAndFlush(any());
    verify(events, never()).publishEvent(any());
  }

  @Test
  void anUnknownBoatIsNotFound() {
    UUID id = UUID.randomUUID();
    when(boats.findById(id)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.reserve(id)).isInstanceOf(BoatNotFoundException.class);
  }
}
