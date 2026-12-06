package pt.ua.tqs.barkito.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/**
 * The simulator's load mode (simulator/load.yml) plays the same fleet as the normal scenario, only
 * faster, and with no scripted faults so the load is telemetry alone (BRK-1263, SLO3).
 */
class LoadScenarioTest {

  private static final Path SCENARIO = Path.of("../simulator/scenario.yml");
  private static final Path LOAD = Path.of("../simulator/load.yml");

  /** SLO3 (Product Specification): telemetry lag p95 under 2 s at 40 readings per second. */
  private static final double SLO3_READINGS_PER_SECOND = 40.0;

  private static final double RATE_TOLERANCE = 0.01;

  private static Map<String, Object> scenario;
  private static Map<String, Object> load;

  @BeforeAll
  static void readTheScenarios() throws IOException {
    scenario = new Yaml().load(Files.readString(SCENARIO));
    load = new Yaml().load(Files.readString(LOAD));
  }

  @SuppressWarnings("unchecked")
  private static List<Map<String, Object>> list(Map<String, Object> file, String key) {
    return (List<Map<String, Object>>) file.get(key);
  }

  @SuppressWarnings("unchecked")
  private static Map<String, Object> simulation(Map<String, Object> file) {
    return (Map<String, Object>) file.get("simulation");
  }

  @Test
  void theFleetIsTheSameAsTheNormalScenario() {
    assertThat(load.get("fleetId")).isEqualTo(scenario.get("fleetId"));
    assertThat(list(load, "hubs")).isEqualTo(list(scenario, "hubs"));
    assertThat(list(load, "vehicles")).isEqualTo(list(scenario, "vehicles"));
  }

  @Test
  void theLoadIsTelemetryAlone() {
    assertThat(load).doesNotContainKey("faults");
  }

  @Test
  void theFleetEmitsFortyReadingsPerSecond() {
    double interval = ((Number) simulation(load).get("emissionIntervalSeconds")).doubleValue();
    int vehicles = list(load, "vehicles").size();

    assertThat(vehicles / interval).isCloseTo(SLO3_READINGS_PER_SECOND, within(RATE_TOLERANCE));
  }
}
