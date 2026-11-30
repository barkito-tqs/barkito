package pt.ua.tqs.barkito.bdd;

import io.cucumber.java.After;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Removes the docks, berths, boats, reservations, tickets and Field Technicians a scenario stored
 * in PostgreSQL, so that the fixed codes and names of the features ("B-16", "Old Market") are free
 * again for the next scenario. The docks and technicians the dev profile seeds, and their boats,
 * stay: other tests read them. Rows go in the order their foreign keys allow.
 */
public class ScenarioCleanup {

  /** The ids of the docks of {@code DevDockSeeder} share this prefix. */
  private static final String SEEDED_DOCK = "d0c0a000-%";

  /** The ids of the technicians of {@code DevTechnicianSeeder}. */
  private static final String SEEDED_TECHNICIAN_1 = "7ec40000-0000-4000-8000-000000000001";

  private static final String SEEDED_TECHNICIAN_2 = "7ec40000-0000-4000-8000-000000000002";

  @Autowired private JdbcTemplate jdbc;

  @After(order = 0)
  public void removeTheScenarioData() {
    String scenarioBoats = "select id from boat where home_dock_id::text not like ?";
    String scenarioTechnicians = "select id from field_technician where id::text not in (?, ?)";
    String scenarioTickets =
        "select id from ticket where boat_id in (%s) or technician_id in (%s)"
            .formatted(scenarioBoats, scenarioTechnicians);
    Object[] ticketArgs = {SEEDED_DOCK, SEEDED_TECHNICIAN_1, SEEDED_TECHNICIAN_2};

    jdbc.update(
        "delete from ticket_note where ticket_id in (%s) or technician_id in (%s)"
            .formatted(scenarioTickets, scenarioTechnicians),
        SEEDED_DOCK,
        SEEDED_TECHNICIAN_1,
        SEEDED_TECHNICIAN_2,
        SEEDED_TECHNICIAN_1,
        SEEDED_TECHNICIAN_2);
    jdbc.update(
        "delete from ticket where boat_id in (%s) or technician_id in (%s)"
            .formatted(scenarioBoats, scenarioTechnicians),
        ticketArgs);
    jdbc.update(
        "delete from reservation where boat_id in (%s)".formatted(scenarioBoats), SEEDED_DOCK);
    jdbc.update(
        "delete from technician_dock where dock_id::text not like ? or technician_id in (%s)"
            .formatted(scenarioTechnicians),
        SEEDED_DOCK,
        SEEDED_TECHNICIAN_1,
        SEEDED_TECHNICIAN_2);
    jdbc.update(
        "delete from field_technician where id::text not in (?, ?)",
        SEEDED_TECHNICIAN_1,
        SEEDED_TECHNICIAN_2);
    jdbc.update("delete from boat where home_dock_id::text not like ?", SEEDED_DOCK);
    jdbc.update("delete from berth where dock_id::text not like ?", SEEDED_DOCK);
    jdbc.update("delete from dock where id::text not like ?", SEEDED_DOCK);
  }
}
