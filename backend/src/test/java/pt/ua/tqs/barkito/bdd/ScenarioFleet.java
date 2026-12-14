package pt.ua.tqs.barkito.bdd;

import io.cucumber.spring.ScenarioScope;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;
import pt.ua.tqs.barkito.fleet.models.TestDocks;
import pt.ua.tqs.barkito.fleet.repository.DockRepository;

/**
 * The docks and boats one scenario created, by name and code, so step classes can share them. The
 * database is shared by every scenario, so names and codes repeat there; these ids do not.
 */
@Component
@ScenarioScope
public class ScenarioFleet {

  private final DockRepository dockRepository;
  private final Map<String, UUID> docks = new HashMap<>();
  private final Map<String, UUID> boats = new HashMap<>();
  private UUID homeDock;

  public ScenarioFleet(DockRepository dockRepository) {
    this.dockRepository = dockRepository;
  }

  /**
   * A dock of this scenario's own for boats that must have a home dock but whose scenario does not
   * care which; boats cannot be stored without an existing one.
   */
  public UUID homeDock() {
    if (homeDock == null) {
      homeDock = dockRepository.save(TestDocks.uniqueDock("Home")).id();
    }
    return homeDock;
  }

  public void dock(String name, UUID id) {
    docks.put(name, id);
  }

  public UUID dock(String name) {
    return docks.get(name);
  }

  public void boat(String code, UUID id) {
    boats.put(code, id);
  }

  public UUID boat(String code) {
    return boats.get(code);
  }

  /** Whether the boat is one of this scenario's, and not one the dev profile seeds. */
  public boolean hasBoat(UUID id) {
    return boats.containsValue(id);
  }
}
