package pt.ua.tqs.barkito.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/**
 * The simulator's E2E mode (simulator/e2e.yml, BRK-1440) plays the same fleet as the normal
 * scenario, with no scripted faults and trips short enough for a browser test to wait for.
 */
class E2eScenarioTest {

  private static final Path SCENARIO = Path.of("../simulator/scenario.yml");
  private static final Path E2E = Path.of("../simulator/e2e.yml");

  /** The longest trip between two docks an E2E test waits for. */
  private static final double MAX_TRIP_SECONDS = 40.0;

  private static final double EARTH_RADIUS_KM = 6371.0;
  private static final double SECONDS_PER_HOUR = 3600.0;

  private static Map<String, Object> scenario;
  private static Map<String, Object> e2e;

  @BeforeAll
  static void readTheScenarios() throws IOException {
    scenario = new Yaml().load(Files.readString(SCENARIO));
    e2e = new Yaml().load(Files.readString(E2E));
  }

  @SuppressWarnings("unchecked")
  private static List<Map<String, Object>> list(Map<String, Object> file, String key) {
    return (List<Map<String, Object>>) file.get(key);
  }

  @SuppressWarnings("unchecked")
  private static Map<String, Object> simulation(Map<String, Object> file) {
    return (Map<String, Object>) file.get("simulation");
  }

  @SuppressWarnings("unchecked")
  private static double coordinate(Map<String, Object> hub, String key) {
    return ((Number) ((Map<String, Object>) hub.get("position")).get(key)).doubleValue();
  }

  /** Distance along the Earth's surface (Haversine), as the simulator measures a trip. */
  private static double kilometres(Map<String, Object> from, Map<String, Object> to) {
    double lat1 = Math.toRadians(coordinate(from, "lat"));
    double lat2 = Math.toRadians(coordinate(to, "lat"));
    double dLat = lat2 - lat1;
    double dLon = Math.toRadians(coordinate(to, "lon") - coordinate(from, "lon"));
    double a =
        Math.pow(Math.sin(dLat / 2), 2)
            + Math.cos(lat1) * Math.cos(lat2) * Math.pow(Math.sin(dLon / 2), 2);
    return 2 * EARTH_RADIUS_KM * Math.asin(Math.sqrt(a));
  }

  @Test
  void theFleetIsTheSameAsTheNormalScenario() {
    assertThat(e2e.get("fleetId")).isEqualTo(scenario.get("fleetId"));
    assertThat(list(e2e, "hubs")).isEqualTo(list(scenario, "hubs"));
    assertThat(list(e2e, "vehicles")).isEqualTo(list(scenario, "vehicles"));
  }

  @Test
  void noBoatGetsAFaultDuringATest() {
    assertThat(e2e).doesNotContainKey("faults");
    assertThat(simulation(e2e)).containsEntry("faultProbability", 0);
    assertThat(simulation(e2e)).containsEntry("tripProbability", 0);
  }

  @Test
  void everyTripBetweenTwoDocksIsShort() {
    double speedKmh = ((Number) simulation(e2e).get("rideSpeedKmh")).doubleValue();
    List<Map<String, Object>> hubs = list(e2e, "hubs");

    double longest =
        hubs.stream()
            .flatMap(from -> hubs.stream().map(to -> kilometres(from, to)))
            .max(Double::compare)
            .orElseThrow();

    assertThat(longest / speedKmh * SECONDS_PER_HOUR).isLessThanOrEqualTo(MAX_TRIP_SECONDS);
  }

  @Test
  void theBoatsReportEverySecond() {
    double interval = ((Number) simulation(e2e).get("emissionIntervalSeconds")).doubleValue();

    assertThat(interval).isLessThanOrEqualTo(1.0);
  }
}
