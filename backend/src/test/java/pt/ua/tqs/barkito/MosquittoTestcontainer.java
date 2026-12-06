package pt.ua.tqs.barkito;

import org.testcontainers.containers.GenericContainer;

/**
 * The MQTT broker the fleet telemetry simulator talks to, in the version its own integration tests
 * use. Shared by the MQTT adapter tests of one JVM.
 */
public final class MosquittoTestcontainer {

  private static final int MQTT_PORT = 1883;

  private static final GenericContainer<?> BROKER =
      new GenericContainer<>("eclipse-mosquitto:2.0.22")
          .withCommand("mosquitto", "-c", "/mosquitto-no-auth.conf")
          .withExposedPorts(MQTT_PORT);

  private MosquittoTestcontainer() {}

  /** The broker's address, starting it on first use. */
  public static synchronized String uri() {
    if (!BROKER.isRunning()) {
      BROKER.start();
    }
    return "tcp://%s:%d".formatted(BROKER.getHost(), BROKER.getMappedPort(MQTT_PORT));
  }
}
