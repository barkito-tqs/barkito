package pt.ua.tqs.barkito.telemetry.adapter.mqtt;

import jakarta.annotation.PreDestroy;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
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
import pt.ua.tqs.barkito.telemetry.port.TelemetrySource;

/**
 * Telemetry from the fleet telemetry simulator over MQTT: every message on {@code
 * fleet/{fleetId}/vehicles/+/telemetry} is handed to the subscribers as JSON text. Until the broker
 * answers it keeps trying every few seconds; after that, Paho reconnects on its own and the
 * subscription is made again on every connection.
 */
@Component
@ConditionalOnProperty(name = "barkito.mqtt.enabled", havingValue = "true")
public class MqttTelemetrySource implements TelemetrySource {

  private static final Logger LOG = LoggerFactory.getLogger(MqttTelemetrySource.class);
  private static final int QOS_AT_LEAST_ONCE = 1;
  private static final long RETRY_SECONDS = 5;

  private final String topic;
  private final MqttClient client;
  private final List<Consumer<String>> subscribers = new CopyOnWriteArrayList<>();
  private final CountDownLatch firstSubscription = new CountDownLatch(1);
  private final ScheduledExecutorService connector = Executors.newSingleThreadScheduledExecutor();
  private volatile boolean running;

  public MqttTelemetrySource(
      @Value("${barkito.mqtt.uri}") String brokerUri,
      @Value("${barkito.mqtt.fleet-id}") String fleetId) {
    this.topic = "fleet/%s/vehicles/+/telemetry".formatted(fleetId);
    try {
      this.client =
          new MqttClient(
              brokerUri, "barkito-telemetry-" + UUID.randomUUID(), new MemoryPersistence());
    } catch (MqttException e) {
      throw new IllegalStateException("Invalid MQTT broker address " + brokerUri, e);
    }
    client.setCallback(new Callback());
  }

  @Override
  public void subscribe(Consumer<String> payload) {
    subscribers.add(payload);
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
      LOG.warn("Could not close the MQTT connection for telemetry", e);
    }
  }

  /** Waits until the first subscription to the telemetry topic is in place. */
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
      LOG.warn("MQTT broker not reachable for telemetry ({}); trying again", e.getMessage());
      connector.schedule(this::connect, RETRY_SECONDS, TimeUnit.SECONDS);
    }
  }

  private void subscribeToTelemetry() {
    try {
      client.subscribe(topic, QOS_AT_LEAST_ONCE);
      firstSubscription.countDown();
      LOG.info("Subscribed to telemetry on {}", topic);
    } catch (MqttException e) {
      LOG.warn("Could not subscribe to {}; trying again", topic, e);
      connector.schedule(this::subscribeToTelemetry, RETRY_SECONDS, TimeUnit.SECONDS);
    }
  }

  private final class Callback implements MqttCallbackExtended {

    @Override
    public void connectComplete(boolean reconnect, String serverUri) {
      // A blocking call must not run on Paho's callback thread.
      connector.execute(MqttTelemetrySource.this::subscribeToTelemetry);
    }

    @Override
    public void connectionLost(Throwable cause) {
      LOG.warn("Lost the MQTT connection for telemetry; reconnecting", cause);
    }

    /** A subscriber that throws must not make Paho drop the connection. */
    @Override
    public void messageArrived(String messageTopic, MqttMessage message) {
      String payload = new String(message.getPayload(), StandardCharsets.UTF_8);
      for (Consumer<String> subscriber : subscribers) {
        try {
          subscriber.accept(payload);
        } catch (RuntimeException e) {
          LOG.warn("Dropping a telemetry message on {}", messageTopic, e);
        }
      }
    }

    @Override
    public void deliveryComplete(IMqttDeliveryToken token) {
      // Telemetry is only received.
    }
  }
}
