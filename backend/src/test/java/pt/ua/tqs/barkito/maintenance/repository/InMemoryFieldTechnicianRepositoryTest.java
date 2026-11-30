package pt.ua.tqs.barkito.maintenance.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import pt.ua.tqs.barkito.maintenance.models.FieldTechnician;

class InMemoryFieldTechnicianRepositoryTest {

  private final InMemoryFieldTechnicianRepository technicians =
      new InMemoryFieldTechnicianRepository();

  @Test
  void listsTheTechniciansByName() {
    technicians.save(
        new FieldTechnician(
            UUID.randomUUID(), "idp-tiago-ferreira", "Tiago Ferreira", UUID.randomUUID()));
    technicians.save(
        new FieldTechnician(UUID.randomUUID(), "idp-rui-matos", "Rui Matos", UUID.randomUUID()));

    assertThat(technicians.findAll())
        .extracting(FieldTechnician::name)
        .containsExactly("Rui Matos", "Tiago Ferreira");
  }

  @Test
  void savingATechnicianAgainMovesThemToTheirNewDock() {
    UUID id = UUID.randomUUID();
    UUID newDock = UUID.randomUUID();
    technicians.save(
        new FieldTechnician(id, "idp-tiago-ferreira", "Tiago Ferreira", UUID.randomUUID()));

    technicians.save(new FieldTechnician(id, "idp-tiago-ferreira", "Tiago Ferreira", newDock));

    assertThat(technicians.findAll()).singleElement().matches(t -> t.isAssignedTo(newDock));
  }

  @Test
  void findsATechnicianByTheSubjectOfTheirToken() {
    FieldTechnician tiago =
        technicians.save(
            new FieldTechnician(
                UUID.randomUUID(), "dev-technician", "Tiago Ferreira", UUID.randomUUID()));

    assertThat(technicians.findByIdpSubject("dev-technician")).contains(tiago);
    assertThat(technicians.findByIdpSubject("someone-else")).isEmpty();
  }
}
