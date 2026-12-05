package pt.ua.tqs.barkito.trips.adapter.mqtt;

import jakarta.annotation.PreDestroy;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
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
  private static final int QOS_AT_LEAST_ONCE = 1;
  private static final long RETRY_SECONDS = 5;

  private final String fleetId;
  private final Duration timeout;
  private final Clock clock;
  private final ObjectMapper json;
  private final MqttClient client;
  private final Map<String, CompletableFuture<JsonNode>> awaiting = new ConcurrentHashMap<>();
  private final CountDownLatch firstSubscription = new CountDownLatch(1);
  private final ScheduledExecutorService connector = Executors.newSingleThreadScheduledExecutor();
  private volatile boolean running;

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
    try {
      this.client =
          new MqttClient(
              brokerUri, "barkito-commands-" + UUID.randomUUID(), new MemoryPersistence());
    } catch (MqttException e) {
      throw new IllegalStateException("Invalid MQTT broker address " + brokerUri, e);
    }
    client.setCallback(new Callback());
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
      client.publish(
          "fleet/%s/vehicles/%s/commands/%s".formatted(fleetId, boatCode, command),
          message(boatCode, commandId).getBytes(StandardCharsets.UTF_8),
          QOS_AT_LEAST_ONCE,
          false);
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

  /**
   * Connects once the application is ready, after the dev seeders: a reading of a boat the seeder
   * is still activating would collide with it.
   */
  @EventListener(ApplicationReadyEvent.class)
  public void start() {
    running = true;
    connector.execute(this::connect);
  }

  @PreDestroy
  public void stop() {
    running = false;
    connector.shutdownNow();
    try {
      if (client.isConnected()) {
        client.disconnect();
      }
      client.close();
    } catch (MqttException e) {
      LOG.warn("Could not close the MQTT connection for commands", e);
    }
  }

  /** Waits until the first subscription to the responses is in place. */
  public boolean awaitSubscribed(long timeout, TimeUnit unit) throws InterruptedException {
    return firstSubscription.await(timeout, unit);
  }

  private void connect() {
    if (!running) {
      return;
    }
    MqttConnectOptions options = new MqttConnectOptions();
    options.setAutomaticReconnect(true);
    options.setCleanSession(true);
    try {
      client.connect(options);
    } catch (MqttException e) {
      LOG.warn("MQTT broker not reachable for commands ({}); trying again", e.getMessage());
      connector.schedule(this::connect, RETRY_SECONDS, TimeUnit.SECONDS);
    }
  }

  private void subscribeToResponses() {
    String topic = "fleet/%s/vehicles/+/responses".formatted(fleetId);
    try {
      client.subscribe(topic, QOS_AT_LEAST_ONCE);
      firstSubscription.countDown();
      LOG.info("Subscribed to command responses on {}", topic);
    } catch (MqttException e) {
      LOG.warn("Could not subscribe to {}; trying again", topic, e);
      connector.schedule(this::subscribeToResponses, RETRY_SECONDS, TimeUnit.SECONDS);
    }
  }

  private final class Callback implements MqttCallbackExtended {

    @Override
    public void connectComplete(boolean reconnect, String serverUri) {
      // A blocking call must not run on Paho's callback thread.
      connector.execute(MqttBoatControl.this::subscribeToResponses);
    }

    @Override
    public void connectionLost(Throwable cause) {
      LOG.warn("Lost the MQTT connection for commands; reconnecting", cause);
    }

    /** A response nobody waits for (late, or for another Barkito) is ignored. */
    @Override
    public void messageArrived(String topic, MqttMessage message) {
      try {
        JsonNode data =
            json.readTree(new String(message.getPayload(), StandardCharsets.UTF_8)).get("data");
        CompletableFuture<JsonNode> waiting = awaiting.get(data.get("commandId").asString());
        if (waiting != null) {
          waiting.complete(data);
        }
      } catch (RuntimeException e) {
        LOG.warn("Ignoring an unreadable response on {}", topic, e);
      }
    }

    @Override
    public void deliveryComplete(IMqttDeliveryToken token) {
      // Delivery is confirmed by the boat's response, not by the broker.
    }
  }
}
