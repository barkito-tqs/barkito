package pt.ua.tqs.barkito.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/**
 * The fleet telemetry simulator's scenario (simulator/scenario.yml) describes the same fleet the
 * dev profile seeds: its hubs are the seeded docks and its vehicles the seeded boats, so every
 * reading names a dock and a boat Barkito knows (BRK-1263).
 */
class ScenarioMatchesSeedersTest {

  private static final Path SCENARIO = Path.of("../simulator/scenario.yml");

  private static Map<String, Object> scenario;

  @BeforeAll
  static void readTheScenario() throws IOException {
    scenario = new Yaml().load(Files.readString(SCENARIO));
  }

  @SuppressWarnings("unchecked")
  private static List<Map<String, Object>> list(String key) {
    return (List<Map<String, Object>>) scenario.get(key);
  }

  @SuppressWarnings("unchecked")
  private static Map<String, Object> simulation() {
    return (Map<String, Object>) scenario.get("simulation");
  }

  @Test
  void theFleetIsTheOneBarkitoSubscribesTo() {
    assertThat(scenario.get("fleetId")).isEqualTo("barkito");
  }

  @SuppressWarnings("unchecked")
  @Test
  void everyHubIsASeededDockAtItsPosition() {
    List<String> hubs =
        list("hubs").stream()
            .map(
                hub -> {
                  Map<String, Object> position = (Map<String, Object>) hub.get("position");
                  return "%s %s %s %s"
                      .formatted(
                          hub.get("id"), hub.get("name"), position.get("lat"), position.get("lon"));
                })
            .toList();
    List<String> docks =
        DevDockSeeder.DOCKS.stream()
            .map(
                dock ->
                    "%s %s %s %s"
                        .formatted(dock.id(), dock.name(), dock.latitude(), dock.longitude()))
            .toList();

    assertThat(hubs).containsExactlyElementsOf(docks);
  }

  @Test
  void everySeededBoatStartsAtItsDock() {
    List<String> expected = new ArrayList<>();
    int number = 0;
    for (DevDockSeeder.SeedDock dock : DevDockSeeder.DOCKS) {
      for (int i = 0; i < DevBoatSeeder.TYPES_PER_DOCK.size(); i++) {
        expected.add("BK-%03d %s".formatted(++number, dock.id()));
      }
    }
    expected.add(DevTripSeeder.BOAT_CODE + " " + DevDockSeeder.DOCKS.getFirst().id());

    assertThat(list("vehicles"))
        .extracting(vehicle -> vehicle.get("id") + " " + vehicle.get("hub"))
        .containsExactlyElementsOf(expected);
  }

  /** Boats move only when Barkito unlocks them, and faults come only from the scripted ones. */
  @Test
  void nothingHappensThatBarkitoDidNotAskFor() {
    assertThat(((Number) simulation().get("tripProbability")).doubleValue()).isZero();
    assertThat(((Number) simulation().get("faultProbability")).doubleValue()).isZero();
  }
}
