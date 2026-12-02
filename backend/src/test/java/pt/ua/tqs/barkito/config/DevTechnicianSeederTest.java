package pt.ua.tqs.barkito.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import pt.ua.tqs.barkito.maintenance.models.FieldTechnician;
import pt.ua.tqs.barkito.maintenance.repository.FieldTechnicianRepository;

class DevTechnicianSeederTest {

  private final FieldTechnicianRepository technicians = mock(FieldTechnicianRepository.class);
  private final DevTechnicianSeeder seeder = new DevTechnicianSeeder(technicians);

  @Test
  void seedsTheTwoTechniciansOfTheWebUi() {
    seeder.run(null);

    ArgumentCaptor<FieldTechnician> saved = ArgumentCaptor.forClass(FieldTechnician.class);
    verify(technicians, times(2)).save(saved.capture());
    assertThat(saved.getAllValues())
        .extracting(FieldTechnician::name)
        .containsExactlyInAnyOrder("Rui Matos", "Tiago Ferreira");
  }

  @Test
  void eachTechnicianIsInChargeOfADifferentSeededDock() {
    Set<UUID> seededDocks =
        DevDockSeeder.DOCKS.stream()
            .map(seed -> UUID.fromString(seed.id()))
            .collect(Collectors.toSet());

    assertThat(DevTechnicianSeeder.SEEDED_TECHNICIANS)
        .extracting(FieldTechnician::assignedDockId)
        .doesNotHaveDuplicates()
        .allMatch(seededDocks::contains);
  }

  @Test
  void doesNotSeedATechnicianTwice() {
    when(technicians.existsById(any(UUID.class))).thenReturn(true);

    seeder.run(null);

    verify(technicians, never()).save(any());
  }

  @Test
  void seedsOnlyTheTechnicianThatIsMissing() {
    FieldTechnician tiago = DevTechnicianSeeder.SEEDED_TECHNICIANS.get(0);
    when(technicians.existsById(tiago.id())).thenReturn(true);

    seeder.run(null);

    ArgumentCaptor<FieldTechnician> saved = ArgumentCaptor.forClass(FieldTechnician.class);
    verify(technicians).save(saved.capture());
    assertThat(saved.getValue().name()).isEqualTo("Rui Matos");
  }
}
