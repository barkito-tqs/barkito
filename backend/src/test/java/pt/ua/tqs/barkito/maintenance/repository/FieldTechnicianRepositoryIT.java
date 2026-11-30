package pt.ua.tqs.barkito.maintenance.repository;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.testcontainers.context.ImportTestcontainers;
import pt.ua.tqs.barkito.PostgresTestcontainer;
import pt.ua.tqs.barkito.fleet.models.TestDocks;
import pt.ua.tqs.barkito.fleet.repository.DockRepository;
import pt.ua.tqs.barkito.maintenance.models.FieldTechnician;

@DataJpaTest
@ImportTestcontainers(PostgresTestcontainer.class)
class FieldTechnicianRepositoryIT {

  @Autowired private FieldTechnicianRepository technicians;

  @Autowired private DockRepository docks;

  @Autowired private EntityManager entityManager;

  private FieldTechnician aTechnician(String name, Set<UUID> coveredDocks) {
    UUID id = UUID.randomUUID();
    return technicians.saveAndFlush(new FieldTechnician(id, "idp-" + id, name, coveredDocks));
  }

  @Test
  void findsTechniciansOrderedByName() {
    String suffix = UUID.randomUUID().toString().substring(0, 5);
    aTechnician("Rui " + suffix, Set.of());
    aTechnician("Ana " + suffix, Set.of());

    List<String> names =
        technicians.findAllByOrderByNameAsc().stream().map(FieldTechnician::name).toList();

    assertThat(names.stream().filter(name -> name.endsWith(suffix)))
        .containsExactly("Ana " + suffix, "Rui " + suffix);
  }

  @Test
  void findsByIdpSubject() {
    FieldTechnician technician = aTechnician("Tiago", Set.of());

    assertThat(technicians.findByIdpSubject(technician.idpSubject())).contains(technician);
    assertThat(technicians.findByIdpSubject("idp-" + UUID.randomUUID())).isEmpty();
  }

  @Test
  void storesTheCoveredDocks() {
    UUID market = docks.saveAndFlush(TestDocks.uniqueDock("Market")).id();
    UUID station = docks.saveAndFlush(TestDocks.uniqueDock("Station")).id();
    FieldTechnician technician = aTechnician("Tiago", Set.of(market, station));
    UUID elsewhere = docks.saveAndFlush(TestDocks.uniqueDock("Elsewhere")).id();

    entityManager.clear();
    FieldTechnician reloaded = technicians.findById(technician.id()).orElseThrow();

    assertThat(reloaded.coveredDockIds()).containsExactlyInAnyOrder(market, station);
    assertThat(reloaded.covers(market)).isTrue();
    assertThat(reloaded.covers(elsewhere)).isFalse();
  }

  @Test
  void aTechnicianMayCoverNoDock() {
    FieldTechnician technician = aTechnician("Tiago", Set.of());

    entityManager.clear();

    assertThat(technicians.findById(technician.id()).orElseThrow().coveredDockIds()).isEmpty();
  }

  @Test
  void savingATechnicianAgainReplacesTheDocksTheyCover() {
    UUID market = docks.saveAndFlush(TestDocks.uniqueDock("Market")).id();
    UUID station = docks.saveAndFlush(TestDocks.uniqueDock("Station")).id();
    FieldTechnician technician = aTechnician("Tiago", Set.of(market));

    technicians.saveAndFlush(
        new FieldTechnician(technician.id(), technician.idpSubject(), "Tiago", Set.of(station)));
    entityManager.clear();

    assertThat(technicians.findById(technician.id()).orElseThrow().coveredDockIds())
        .containsExactly(station);
  }
}
