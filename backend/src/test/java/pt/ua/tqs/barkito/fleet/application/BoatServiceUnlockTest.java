package pt.ua.tqs.barkito.fleet.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStateChanged;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatTransitionRefusedException;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.repository.BerthRepository;
import pt.ua.tqs.barkito.fleet.repository.BoatRepository;
import pt.ua.tqs.barkito.fleet.repository.DockRepository;

/** US-12: unlocking puts a boat IN_USE (lifecycle transitions 7 and 8). */
@ExtendWith(MockitoExtension.class)
@Requirement("BRK-52")
class BoatServiceUnlockTest {

  private static final int BATTERY_PERCENT = 80;

  @Mock private BoatRepository boats;

  @Mock private DockRepository docks;

  @Mock private BerthRepository berths;

  @Mock private ApplicationEventPublisher events;

  @InjectMocks private BoatService service;

  private static Boat availableBoat() {
    BoatStatus status = new BoatStatus(BATTERY_PERCENT, null, null, true, false, List.of());
    return Boat.restore(
        UUID.randomUUID(),
        "B-07",
        BoatType.STANDARD,
        UUID.randomUUID(),
        BoatState.AVAILABLE,
        status,
        "722692");
  }

  private static DataIntegrityViolationException violationOf(String constraint) {
    return new DataIntegrityViolationException(
        "duplicate", new ConstraintViolationException("duplicate", null, constraint));
  }

  @Test
  void aTakenUnlockCodeIsReplacedByAnotherOnRegistration() {
    UUID dock = UUID.randomUUID();
    when(docks.existsById(dock)).thenReturn(true);
    when(boats.saveAndFlush(any(Boat.class)))
        .thenThrow(violationOf(BoatService.UNLOCK_CODE_CONSTRAINT))
        .thenAnswer(call -> call.getArgument(0));

    Boat boat = service.register("B-07", BoatType.STANDARD, dock);

    assertThat(boat.code()).isEqualTo("B-07");
    verify(boats, times(2)).saveAndFlush(any(Boat.class));
  }

  @Test
  @Requirement("BRK-42")
  void aBoatCodeTakenAtTheSameTimeIsStillADuplicate() {
    UUID dock = UUID.randomUUID();
    when(docks.existsById(dock)).thenReturn(true);
    when(boats.saveAndFlush(any(Boat.class))).thenThrow(violationOf("boat_code_key"));

    assertThatThrownBy(() -> service.register("B-07", BoatType.STANDARD, dock))
        .isInstanceOf(DuplicateBoatCodeException.class);
  }

  @Test
  void findsABoatByItsUnlockCode() {
    Boat boat = availableBoat();
    when(boats.findByUnlockCode("722692")).thenReturn(Optional.of(boat));

    assertThat(service.findByUnlockCode("722692")).contains(boat);
  }

  @Test
  void unlockingPutsTheBoatInUseAndPublishesTheChange() {
    Boat boat = availableBoat();
    when(boats.findById(boat.id())).thenReturn(Optional.of(boat));
    when(boats.saveAndFlush(any(Boat.class))).thenAnswer(call -> call.getArgument(0));

    Boat unlocked = service.unlock(boat.id());

    assertThat(unlocked.state()).isEqualTo(BoatState.IN_USE);
    verify(events).publishEvent(new BoatStateChanged(unlocked, BoatState.AVAILABLE));
  }

  @Test
  void aConcurrentChangeOfTheBoatRefusesTheUnlock() {
    Boat boat = availableBoat();
    when(boats.findById(boat.id())).thenReturn(Optional.of(boat));
    when(boats.saveAndFlush(any(Boat.class)))
        .thenThrow(new OptimisticLockingFailureException("changed"));

    assertThatThrownBy(() -> service.unlock(boat.id()))
        .isInstanceOf(BoatTransitionRefusedException.class)
        .hasMessage("This boat was just taken by someone else.");
  }
}
