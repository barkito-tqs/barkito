package pt.ua.tqs.barkito.trips.adapter.mqtt;

import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import pt.ua.tqs.barkito.mqtt.MqttConnection;
import pt.ua.tqs.barkito.trips.port.BoatCommandRejectedException;
import pt.ua.tqs.barkito.trips.port.BoatCommandTimeoutException;
import pt.ua.tqs.barkito.trips.port.BoatControl;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Commands to the boats of the fleet telemetry simulator over MQTT. A command goes to {@code
 * fleet/{fleetId}/vehicles/{code}/commands/{lock|unlock}} and waits for the response with its
 * {@code commandId} on {@code .../responses}; it expires on the boat when the wait is over, so a
 * late command is never carried out.
 */
@Component
@ConditionalOnProperty(name = "barkito.mqtt.enabled", havingValue = "true")
public class MqttBoatControl implements BoatControl {

  private static final Logger LOG = LoggerFactory.getLogger(MqttBoatControl.class);
  private static final String CONTRACT_VERSION = "1.0.0";
  private static final String COMPLETED = "COMPLETED";

  private final String fleetId;
  private final Duration timeout;
  private final Clock clock;
  private final ObjectMapper json;
  private final MqttConnection connection;
  private final Map<String, CompletableFuture<JsonNode>> awaiting = new ConcurrentHashMap<>();

  public MqttBoatControl(
      @Value("${barkito.mqtt.uri}") String brokerUri,
      @Value("${barkito.mqtt.fleet-id}") String fleetId,
      @Value("${barkito.mqtt.command-timeout}") Duration timeout,
      Clock clock,
      ObjectMapper json) {
    this.fleetId = fleetId;
    this.timeout = timeout;
    this.clock = clock;
    this.json = json;
    this.connection =
        new MqttConnection(
            brokerUri,
            "barkito-commands-",
            "fleet/%s/vehicles/+/responses".formatted(fleetId),
            (topic, payload) -> answer(payload));
  }

  @Override
  public void lock(String boatCode) {
    send(boatCode, "lock");
  }

  @Override
  public void unlock(String boatCode) {
    send(boatCode, "unlock");
  }

  private void send(String boatCode, String command) {
    String commandId = UUID.randomUUID().toString();
    CompletableFuture<JsonNode> response = new CompletableFuture<>();
    awaiting.put(commandId, response);
    try {
      connection.publish(
          "fleet/%s/vehicles/%s/commands/%s".formatted(fleetId, boatCode, command),
          message(boatCode, commandId));
      JsonNode data = response.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
      if (!COMPLETED.equals(data.get("status").asString())) {
        throw new BoatCommandRejectedException(boatCode, command, data.get("reason").asString());
      }
    } catch (MqttException | TimeoutException | ExecutionException e) {
      LOG.warn("No answer to {} from {}", command, boatCode, e);
      throw new BoatCommandTimeoutException(boatCode, command);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new BoatCommandTimeoutException(boatCode, command);
    } finally {
      awaiting.remove(commandId);
    }
  }

  private String message(String boatCode, String commandId) {
    Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
    ObjectNode message = json.createObjectNode();
    message.put("schemaVersion", CONTRACT_VERSION);
    message.put("messageId", UUID.randomUUID().toString());
    message.put("type", "command");
    message.put("timestamp", now.toString());
    message.put("fleetId", fleetId);
    message.put("vehicleId", boatCode);
    ObjectNode data = message.putObject("data");
    data.put("commandId", commandId);
    data.put("expiresAt", now.plus(timeout).toString());
    return message.toString();
  }

  /** Completes the command waiting for this response; one nobody waits for is ignored. */
  private void answer(String payload) {
    JsonNode data = json.readTree(payload).get("data");
    CompletableFuture<JsonNode> waiting = awaiting.get(data.get("commandId").asString());
    if (waiting != null) {
      waiting.complete(data);
    }
  }

  /** Connects once the application is ready, after the dev seeders. */
  @EventListener(ApplicationReadyEvent.class)
  public void start() {
    connection.start();
  }

  @PreDestroy
  public void stop() {
    connection.stop();
  }

  /** Waits until the first subscription to the responses is in place. */
  public boolean awaitSubscribed(long timeout, TimeUnit unit) throws InterruptedException {
    return connection.awaitSubscribed(timeout, unit);
  }
}
