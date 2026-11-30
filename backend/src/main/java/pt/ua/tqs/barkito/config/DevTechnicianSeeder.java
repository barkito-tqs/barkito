package pt.ua.tqs.barkito.config;

import java.util.List;
import java.util.UUID;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import pt.ua.tqs.barkito.maintenance.models.FieldTechnician;
import pt.ua.tqs.barkito.maintenance.repository.FieldTechnicianRepository;

/**
 * Development data: the two Field Technicians of the web UI, each in charge of one dock seeded by
 * {@link DevDockSeeder} (Old Market and Station), until the operator assigns docks (US-39). The
 * other docks have no technician and get help from the nearest one (BR17). Tiago signs in with the
 * technician token of dev-tokens.env (US-22). Runs only with the {@code dev} profile, and seeds
 * each technician once.
 */
@Component
@Profile("dev")
public class DevTechnicianSeeder implements ApplicationRunner {

  static final List<FieldTechnician> SEEDED_TECHNICIANS =
      List.of(
          new FieldTechnician(
              UUID.fromString("7ec40000-0000-4000-8000-000000000001"),
              "dev-technician",
              "Tiago Ferreira",
              dock(1)),
          new FieldTechnician(
              UUID.fromString("7ec40000-0000-4000-8000-000000000002"),
              "dev-technician-rui",
              "Rui Matos",
              dock(4)));

  private final FieldTechnicianRepository technicians;

  public DevTechnicianSeeder(FieldTechnicianRepository technicians) {
    this.technicians = technicians;
  }

  /** The id of the n-th dock of {@link DevDockSeeder#DOCKS}. */
  private static UUID dock(int number) {
    return UUID.fromString(DevDockSeeder.DOCKS.get(number - 1).id());
  }

  @Override
  public void run(ApplicationArguments args) {
    SEEDED_TECHNICIANS.stream()
        .filter(technician -> !technicians.existsById(technician.id()))
        .forEach(technicians::save);
  }
}
