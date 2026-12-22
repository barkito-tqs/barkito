package pt.ua.tqs.barkito.config;

import java.util.List;
import java.util.UUID;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import pt.ua.tqs.barkito.maintenance.models.FieldTechnician;
import pt.ua.tqs.barkito.maintenance.repository.FieldTechnicianRepository;

/**
 * Development data: the two Field Technicians of the web UI, each in charge of one dock seeded by
 * {@link DevDockSeeder} (Old Market and Station), until the operator assigns docks (US-39). The
 * other docks have no technician and get help from the nearest one (BR17). Their idp subjects are
 * the ids of the Keycloak users {@code technician} (Tiago) and {@code technician-rui} (Rui) in
 * barkito-realm.json, so signing in finds them (US-22). Seeds each technician once.
 */
@Component
@Profile({"dev", "demo"})
@Order(DevDockSeeder.ORDER + 1)
public class DevTechnicianSeeder implements ApplicationRunner {

  static final List<FieldTechnician> SEEDED_TECHNICIANS =
      List.of(
          new FieldTechnician(
              UUID.fromString("7ec40000-0000-4000-8000-000000000001"),
              "50d03946-1de4-44a8-b4ca-743cf7594871",
              "Tiago Ferreira",
              dock(1)),
          new FieldTechnician(
              UUID.fromString("7ec40000-0000-4000-8000-000000000002"),
              "4851191f-7c08-4a19-b80c-47c0d70298df",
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
