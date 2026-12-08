package pt.ua.tqs.barkito.maintenance.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.testcontainers.context.ImportTestcontainers;
import org.springframework.dao.DataIntegrityViolationException;
import pt.ua.tqs.barkito.PostgresTestcontainer;
import pt.ua.tqs.barkito.fleet.models.TestDocks;
import pt.ua.tqs.barkito.fleet.repository.DockRepository;
import pt.ua.tqs.barkito.maintenance.models.FieldTechnician;

@DataJpaTest
@ImportTestcontainers(PostgresTestcontainer.class)
@Requirement("BRK-62")
class FieldTechnicianRepositoryIT {

  @Autowired private FieldTechnicianRepository technicians;

  @Autowired private DockRepository docks;

  @Autowired private EntityManager entityManager;

  private UUID aDock(String name) {
    return docks.saveAndFlush(TestDocks.uniqueDock(name)).id();
  }

  private FieldTechnician aTechnician(String name, UUID assignedDock) {
    UUID id = UUID.randomUUID();
    return technicians.saveAndFlush(new FieldTechnician(id, "idp-" + id, name, assignedDock));
  }

  @Test
  void findsTechniciansOrderedByName() {
    String suffix = UUID.randomUUID().toString().substring(0, 5);
    aTechnician("Rui " + suffix, aDock("Station"));
    aTechnician("Ana " + suffix, aDock("Market"));

    List<String> names =
        technicians.findAllByOrderByNameAsc().stream().map(FieldTechnician::name).toList();

    assertThat(names.stream().filter(name -> name.endsWith(suffix)))
        .containsExactly("Ana " + suffix, "Rui " + suffix);
  }

  @Test
  void findsByIdpSubject() {
    FieldTechnician technician = aTechnician("Tiago", aDock("Market"));

    assertThat(technicians.findByIdpSubject(technician.idpSubject())).contains(technician);
    assertThat(technicians.findByIdpSubject("idp-" + UUID.randomUUID())).isEmpty();
  }

  @Test
  void storesTheAssignedDock() {
    UUID market = aDock("Market");
    FieldTechnician technician = aTechnician("Tiago", market);
    UUID elsewhere = aDock("Elsewhere");

    entityManager.clear();
    FieldTechnician reloaded = technicians.findById(technician.id()).orElseThrow();

    assertThat(reloaded.assignedDockId()).isEqualTo(market);
    assertThat(reloaded.isAssignedTo(market)).isTrue();
    assertThat(reloaded.isAssignedTo(elsewhere)).isFalse();
  }

  @Test
  void savingATechnicianAgainMovesThemToTheirNewDock() {
    FieldTechnician technician = aTechnician("Tiago", aDock("Market"));
    UUID station = aDock("Station");

    technicians.saveAndFlush(
        new FieldTechnician(technician.id(), technician.idpSubject(), "Tiago", station));
    entityManager.clear();

    assertThat(technicians.findById(technician.id()).orElseThrow().isAssignedTo(station)).isTrue();
  }

  @Test
  void aDockHasAtMostOneTechnician() {
    UUID market = aDock("Market");
    aTechnician("Tiago", market);

    assertThatThrownBy(() -> aTechnician("Rui", market))
        .isInstanceOf(DataIntegrityViolationException.class);
  }
}
