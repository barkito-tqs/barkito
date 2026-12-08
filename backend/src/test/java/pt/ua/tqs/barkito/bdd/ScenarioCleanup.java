package pt.ua.tqs.barkito.bdd;

import io.cucumber.java.After;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Removes the docks, berths, boats, reservations and their hold fees, trips, tickets and Field
 * Technicians a scenario stored in PostgreSQL, so that the fixed codes and names of the features
 * ("B-16", "Old Market") are free again for the next scenario. The docks and technicians the dev
 * profile seeds, and their boats, stay: other tests read them. Rows go in the order their foreign
 * keys allow.
 *
 * <p>It assumes scenarios and integration tests run sequentially in one JVM: parallel execution in
 * the same JVM would let its blanket deletes remove the rows of other tests. The seeded rows stay
 * safe only while no scenario touches the seeded {@code BK-*} boats or adds berths to the seeded
 * {@code d0c0a000-*} docks.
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
    // A trip started from a reservation refers to it (US-12), so trips go first.
    jdbc.update(
        "delete from payment where trip_id in (select id from trip where boat_id in (%s))"
            .formatted(scenarioBoats),
        SEEDED_DOCK);
    jdbc.update("delete from trip where boat_id in (%s)".formatted(scenarioBoats), SEEDED_DOCK);
    jdbc.update(
        "delete from payment where reservation_id in (select id from reservation where boat_id in (%s))"
            .formatted(scenarioBoats),
        SEEDED_DOCK);
    jdbc.update(
        "delete from reservation where boat_id in (%s)".formatted(scenarioBoats), SEEDED_DOCK);
    jdbc.update(
        "delete from field_technician where id::text not in (?, ?)",
        SEEDED_TECHNICIAN_1,
        SEEDED_TECHNICIAN_2);
    jdbc.update("delete from boat where home_dock_id::text not like ?", SEEDED_DOCK);
    jdbc.update("delete from berth where dock_id::text not like ?", SEEDED_DOCK);
    jdbc.update("delete from dock where id::text not like ?", SEEDED_DOCK);
  }
}
