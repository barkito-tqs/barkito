package pt.ua.tqs.barkito.fleet.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStateChanged;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.repository.BoatRepository;
import pt.ua.tqs.barkito.fleet.repository.DockRepository;

@ExtendWith(MockitoExtension.class)
@Requirement("BRK-42")
class BoatServiceTest {

  private static final UUID DOCK = UUID.randomUUID();

  @Mock private BoatRepository boats;

  @Mock private DockRepository docks;

  @Mock private ApplicationEventPublisher events;

  @InjectMocks private BoatService service;

  @BeforeEach
  void saveReturnsTheBoat() {
    lenient().when(boats.saveAndFlush(any(Boat.class))).thenAnswer(call -> call.getArgument(0));
  }

  @Test
  void registersANewBoatAsInactive() {
    when(docks.existsById(DOCK)).thenReturn(true);

    Boat boat = service.register("B-16", BoatType.STANDARD, DOCK);

    assertThat(boat.state()).isEqualTo(BoatState.INACTIVE);
    assertThat(boat.homeDockId()).isEqualTo(DOCK);
    verify(boats).saveAndFlush(boat);
  }

  @Test
  void aCodeTakenMeanwhileIsADuplicate() {
    when(docks.existsById(DOCK)).thenReturn(true);
    when(boats.saveAndFlush(any(Boat.class))).thenThrow(new DataIntegrityViolationException("x"));

    assertThatThrownBy(() -> service.register("B-16", BoatType.STANDARD, DOCK))
        .isInstanceOf(DuplicateBoatCodeException.class)
        .hasMessageContaining("B-16");
  }

  @Test
  void normalisesTheCodeSoDuplicatesDifferingInCaseAreCaught() {
    when(docks.existsById(DOCK)).thenReturn(true);

    Boat boat = service.register("  b-16 ", BoatType.XL, DOCK);

    assertThat(boat.code()).isEqualTo("B-16");
    verify(boats).existsByCode("B-16");
  }

  @Test
  @Requirement("BRK-51")
  void releasePublishesTheStateChange() {
    UUID id = UUID.randomUUID();
    Boat reserved = Boat.restore(id, "B-12", BoatType.STANDARD, DOCK, BoatState.RESERVED, null);
    when(boats.findById(id)).thenReturn(Optional.of(reserved));

    Boat released = service.release(id);

    assertThat(released.state()).isEqualTo(BoatState.AVAILABLE);
    verify(events).publishEvent(new BoatStateChanged(released, BoatState.RESERVED));
  }

  @Test
  @Requirement("BRK-71")
  void findsSeveralBoatsAtOnce() {
    Boat boat = Boat.register("B-16", BoatType.STANDARD, DOCK);
    when(boats.findAllById(List.of(boat.id()))).thenReturn(List.of(boat));

    assertThat(service.findAllById(List.of(boat.id()))).containsExactly(boat);
  }
}
