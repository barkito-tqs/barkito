package pt.ua.tqs.barkito.trips.adapter.mqtt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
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
import pt.ua.tqs.barkito.trips.port.BoatCommandRejectedException;
import pt.ua.tqs.barkito.trips.port.BoatCommandTimeoutException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Lock and unlock commands go to the boat over a real Mosquitto broker, and its response decides
 * the outcome (BRK-1263). A test client stands in for the simulator.
 */
@Requirement("BRK-53")
class MqttBoatControlIT {

  private static final Instant NOW = Instant.parse("2026-12-04T10:00:00Z");
  private static final Duration TIMEOUT = Duration.ofSeconds(2);
  private static final long WAIT_SECONDS = 10;
  private static final int QOS_AT_LEAST_ONCE = 1;

  private final ObjectMapper json = new ObjectMapper();
  private final BlockingQueue<String> commandTopics = new LinkedBlockingQueue<>();
  private final BlockingQueue<JsonNode> commands = new LinkedBlockingQueue<>();
  private MqttBoatControl control;
  private MqttClient simulator;

  @BeforeEach
  void connect() throws Exception {
    String broker = MosquittoTestcontainer.uri();
    control =
        new MqttBoatControl(broker, "barkito", TIMEOUT, Clock.fixed(NOW, ZoneOffset.UTC), json);
    control.start();
    assertThat(control.awaitSubscribed(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();
    simulator = new MqttClient(broker, "simulator-" + UUID.randomUUID(), new MemoryPersistence());
    simulator.connect();
  }

  @AfterEach
  void disconnect() throws MqttException {
    control.stop();
    simulator.disconnect();
    simulator.close();
  }

  /** The simulator answers every command with this status and reason. */
  private void theSimulatorAnswers(String status, String reason) throws MqttException {
    simulator.subscribe(
        "fleet/barkito/vehicles/+/commands/+",
        QOS_AT_LEAST_ONCE,
        (topic, message) -> {
          JsonNode command =
              json.readTree(new String(message.getPayload(), StandardCharsets.UTF_8));
          commandTopics.add(topic);
          commands.add(command);
          String vehicle = command.get("vehicleId").asString();
          String name = topic.substring(topic.lastIndexOf('/') + 1);
          String response =
              """
              {"schemaVersion":"1.0.0","messageId":"%s","type":"response",
              "timestamp":"2026-12-04T10:00:01Z","fleetId":"barkito","vehicleId":"%s",
              "data":{"commandId":"%s","command":"%s","status":"%s","reason":%s}}"""
                  .formatted(
                      UUID.randomUUID(),
                      vehicle,
                      command.get("data").get("commandId").asString(),
                      name,
                      status,
                      reason == null ? "null" : "\"%s\"".formatted(reason));
          new Thread(
                  () -> {
                    try {
                      simulator.publish(
                          "fleet/barkito/vehicles/%s/responses".formatted(vehicle),
                          response.getBytes(StandardCharsets.UTF_8),
                          QOS_AT_LEAST_ONCE,
                          false);
                    } catch (MqttException e) {
                      throw new IllegalStateException(e);
                    }
                  })
              .start();
        });
  }

  @Test
  void aCompletedLockReturnsAfterSendingTheCommandOfTheContract() throws Exception {
    theSimulatorAnswers("COMPLETED", null);

    control.lock("BK-T01");

    assertThat(commandTopics.poll(WAIT_SECONDS, TimeUnit.SECONDS))
        .isEqualTo("fleet/barkito/vehicles/BK-T01/commands/lock");
    JsonNode command = commands.poll(WAIT_SECONDS, TimeUnit.SECONDS);
    assertThat(command.get("schemaVersion").asString()).isEqualTo("1.0.0");
    assertThat(command.get("type").asString()).isEqualTo("command");
    assertThat(command.get("timestamp").asString()).isEqualTo("2026-12-04T10:00:00Z");
    assertThat(command.get("fleetId").asString()).isEqualTo("barkito");
    assertThat(command.get("vehicleId").asString()).isEqualTo("BK-T01");
    assertThat(UUID.fromString(command.get("messageId").asString())).isNotNull();
    assertThat(UUID.fromString(command.get("data").get("commandId").asString())).isNotNull();
    assertThat(command.get("data").get("expiresAt").asString()).isEqualTo("2026-12-04T10:00:02Z");
  }

  @Test
  @Requirement("BRK-52")
  void anUnlockGoesToItsOwnTopic() throws Exception {
    theSimulatorAnswers("COMPLETED", null);

    control.unlock("BK-T01");

    assertThat(commandTopics.poll(WAIT_SECONDS, TimeUnit.SECONDS))
        .isEqualTo("fleet/barkito/vehicles/BK-T01/commands/unlock");
  }

  @Test
  void aRejectedLockFailsWithTheBoatsReason() throws Exception {
    theSimulatorAnswers("REJECTED", "NOT_AT_HUB");

    assertThatThrownBy(() -> control.lock("BK-T01"))
        .isInstanceOfSatisfying(
            BoatCommandRejectedException.class,
            e -> assertThat(e.reason()).isEqualTo("NOT_AT_HUB"));
  }

  @Test
  void aLockWithNoAnswerTimesOut() {
    assertThatThrownBy(() -> control.lock("BK-T01"))
        .isInstanceOf(BoatCommandTimeoutException.class);
  }
}
