package pt.ua.tqs.barkito.maintenance.application;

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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pt.ua.tqs.barkito.fleet.application.DockDetails;
import pt.ua.tqs.barkito.fleet.application.DockService;
import pt.ua.tqs.barkito.fleet.models.Dock;
import pt.ua.tqs.barkito.fleet.models.Position;
import pt.ua.tqs.barkito.maintenance.models.FieldTechnician;
import pt.ua.tqs.barkito.maintenance.repository.FieldTechnicianRepository;

@ExtendWith(MockitoExtension.class)
@Requirement("BRK-62")
class FieldTechnicianServiceTest {

  private static final Dock OLD_MARKET =
      new Dock(
          UUID.randomUUID(),
          "Old Market",
          null,
          new Position(40.641817, -8.66465),
          Dock.MAX_BERTHS);
  private static final Dock STATION =
      new Dock(
          UUID.randomUUID(), "Station", null, new Position(40.63892, -8.6531), Dock.MAX_BERTHS);
  private static final Dock SALT_QUAY =
      new Dock(
          UUID.randomUUID(), "Salt Quay", null, new Position(40.64524, -8.65485), Dock.MAX_BERTHS);

  private static final FieldTechnician TIAGO =
      new FieldTechnician(UUID.randomUUID(), "dev-technician", "Tiago Ferreira", OLD_MARKET.id());
  private static final FieldTechnician RUI =
      new FieldTechnician(UUID.randomUUID(), "dev-technician-rui", "Rui Matos", STATION.id());

  @Mock private FieldTechnicianRepository technicians;

  @Mock private DockService docks;

  @Mock private TicketService tickets;

  @InjectMocks private FieldTechnicianService service;

  @BeforeEach
  void tiagoExists() {
    when(technicians.findById(TIAGO.id())).thenReturn(Optional.of(TIAGO));
  }

  @Test
  void aTechnicianMovesToADockWithoutOneAndUnassignedTicketsAreAssignedAgain() {
    when(docks.findById(SALT_QUAY.id()))
        .thenReturn(Optional.of(new DockDetails(SALT_QUAY, List.of())));
    when(technicians.saveAndFlush(any(FieldTechnician.class)))
        .thenAnswer(call -> call.getArgument(0));

    FieldTechnician moved = service.assignDock(TIAGO.id(), SALT_QUAY.id());

    assertThat(moved.assignedDockId()).isEqualTo(SALT_QUAY.id());
    verify(technicians).saveAndFlush(moved);
    verify(tickets).assignUnassignedTickets();
  }

  @Test
  void aDockThatAlreadyHasATechnicianIsRefusedAndNothingChanges() {
    when(docks.findById(STATION.id())).thenReturn(Optional.of(new DockDetails(STATION, List.of())));
    when(technicians.findByAssignedDockId(STATION.id())).thenReturn(Optional.of(RUI));

    assertThatThrownBy(() -> service.assignDock(TIAGO.id(), STATION.id()))
        .isInstanceOf(DockAlreadyAssignedException.class)
        .hasMessageContaining("Station")
        .hasMessageContaining("Rui Matos");
    verify(technicians, never()).saveAndFlush(any());
  }
}
