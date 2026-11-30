package pt.ua.tqs.barkito.bdd;

import io.cucumber.spring.ScenarioScope;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * The docks and boats one scenario created, by name and code, so step classes can share them. The
 * repositories are shared by every scenario, so names and codes repeat there; these ids do not.
 */
@Component
@ScenarioScope
public class ScenarioFleet {

  private final Map<String, UUID> docks = new HashMap<>();
  private final Map<String, UUID> boats = new HashMap<>();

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
}
