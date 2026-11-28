package pt.ua.tqs.barkito.maintenance.adapter.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import pt.ua.tqs.barkito.maintenance.domain.FieldTechnician;

class InMemoryFieldTechnicianRepositoryTest {

  private final InMemoryFieldTechnicianRepository technicians =
      new InMemoryFieldTechnicianRepository();

  @Test
  void listsTheTechniciansByName() {
    technicians.save(
        new FieldTechnician(UUID.randomUUID(), "idp-tiago-ferreira", "Tiago Ferreira", Set.of()));
    technicians.save(
        new FieldTechnician(UUID.randomUUID(), "idp-rui-matos", "Rui Matos", Set.of()));

    assertThat(technicians.findAll())
        .extracting(FieldTechnician::name)
        .containsExactly("Rui Matos", "Tiago Ferreira");
  }

  @Test
  void savingATechnicianAgainReplacesTheDocksTheyCover() {
    UUID id = UUID.randomUUID();
    UUID dock = UUID.randomUUID();
    technicians.save(new FieldTechnician(id, "idp-tiago-ferreira", "Tiago Ferreira", Set.of()));

    technicians.save(new FieldTechnician(id, "idp-tiago-ferreira", "Tiago Ferreira", Set.of(dock)));

    assertThat(technicians.findAll()).singleElement().matches(t -> t.covers(dock));
  }

  @Test
  void findsATechnicianByTheSubjectOfTheirToken() {
    FieldTechnician tiago =
        technicians.save(
            new FieldTechnician(UUID.randomUUID(), "dev-technician", "Tiago Ferreira", Set.of()));

    assertThat(technicians.findByIdpSubject("dev-technician")).contains(tiago);
    assertThat(technicians.findByIdpSubject("someone-else")).isEmpty();
  }
}
