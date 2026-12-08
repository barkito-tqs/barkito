package pt.ua.tqs.barkito.telemetry.adapter.mqtt;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import pt.ua.tqs.barkito.MosquittoTestcontainer;

/** Telemetry the simulator publishes on a real Mosquitto broker reaches Barkito (BRK-1263). */
@Requirement("BRK-45")
class MqttTelemetrySourceIT {

  private static final int QOS_AT_LEAST_ONCE = 1;
  private static final long WAIT_SECONDS = 10;

  private final BlockingQueue<String> received = new LinkedBlockingQueue<>();
  private MqttTelemetrySource source;
  private MqttClient simulator;

  @BeforeEach
  void connect() throws MqttException {
    String broker = MosquittoTestcontainer.uri();
    source = new MqttTelemetrySource(broker, "barkito");
    source.subscribe(received::add);
    source.start();
    simulator = new MqttClient(broker, "simulator-" + UUID.randomUUID(), new MemoryPersistence());
    simulator.connect();
  }

  @AfterEach
  void disconnect() throws MqttException {
    source.stop();
    simulator.disconnect();
    simulator.close();
  }

  private void publish(String topic, String payload) throws MqttException {
    simulator.publish(topic, payload.getBytes(StandardCharsets.UTF_8), QOS_AT_LEAST_ONCE, false);
  }

  @Test
  void deliversTheTelemetryOfEveryBoatOfTheFleet() throws Exception {
    source.awaitSubscribed(WAIT_SECONDS, TimeUnit.SECONDS);

    publish("fleet/barkito/vehicles/BK-001/telemetry", "{\"reading\":1}");
    publish("fleet/barkito/vehicles/BK-002/telemetry", "{\"reading\":2}");

    assertThat(received.poll(WAIT_SECONDS, TimeUnit.SECONDS)).isEqualTo("{\"reading\":1}");
    assertThat(received.poll(WAIT_SECONDS, TimeUnit.SECONDS)).isEqualTo("{\"reading\":2}");
  }

  @Test
  void ignoresOtherFleetsAndOtherMessagesOfTheFleet() throws Exception {
    source.awaitSubscribed(WAIT_SECONDS, TimeUnit.SECONDS);

    publish("fleet/other/vehicles/BK-001/telemetry", "{\"other fleet\":true}");
    publish("fleet/barkito/vehicles/BK-001/events", "{\"event\":true}");
    publish("fleet/barkito/vehicles/BK-001/telemetry", "{\"reading\":3}");

    assertThat(received.poll(WAIT_SECONDS, TimeUnit.SECONDS)).isEqualTo("{\"reading\":3}");
    assertThat(received).isEmpty();
  }
}
