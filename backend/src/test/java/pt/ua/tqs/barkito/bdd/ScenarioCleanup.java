package pt.ua.tqs.barkito.bdd;

import io.cucumber.java.After;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Removes the docks, berths and boats a scenario stored in PostgreSQL, so that the fixed codes and
 * names of the features ("B-16", "Old Market") are free again for the next scenario. The docks the
 * dev profile seeds, and their boats, stay: other tests read them.
 */
public class ScenarioCleanup {

  /** The ids of the docks of {@code DevDockSeeder} share this prefix. */
  private static final String SEEDED_DOCK = "d0c0a000-%";

  @Autowired private JdbcTemplate jdbc;

  @After(order = 0)
  public void removeTheScenarioFleet() {
    jdbc.update("delete from boat where home_dock_id::text not like ?", SEEDED_DOCK);
    jdbc.update("delete from berth where dock_id::text not like ?", SEEDED_DOCK);
    jdbc.update("delete from dock where id::text not like ?", SEEDED_DOCK);
  }
}
