package pt.ua.tqs.barkito.mqtt;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * One connection to the MQTT broker of the fleet telemetry simulator, subscribed to one topic
 * filter. Until the broker answers it keeps trying every few seconds; after that, Paho reconnects
 * on its own and the subscription is made again on every connection. Each message is handed to the
 * handler as its topic and its UTF-8 text; a handler that throws is logged, so Paho never drops the
 * connection because of it. Shared by the telemetry and trips adapters, which may not depend on
 * each other.
 */
public final class MqttConnection {

  private static final Logger LOG = LoggerFactory.getLogger(MqttConnection.class);
  private static final int QOS_AT_LEAST_ONCE = 1;
  private static final long RETRY_SECONDS = 5;

  private final String topicFilter;
  private final BiConsumer<String, String> handler;
  private final MqttClient client;
  private final CountDownLatch firstSubscription = new CountDownLatch(1);
  private final ScheduledExecutorService connector = Executors.newSingleThreadScheduledExecutor();
  private volatile boolean running;

  /**
   * @param clientIdPrefix the start of the MQTT client id; a random suffix keeps it unique
   * @param topicFilter what to subscribe to, for example {@code fleet/barkito/vehicles/+/telemetry}
   * @param handler called with the topic and the text of every message received
   */
  public MqttConnection(
      String brokerUri,
      String clientIdPrefix,
      String topicFilter,
      BiConsumer<String, String> handler) {
    this.topicFilter = topicFilter;
    this.handler = handler;
    try {
      this.client =
          new MqttClient(brokerUri, clientIdPrefix + UUID.randomUUID(), new MemoryPersistence());
    } catch (MqttException e) {
      throw new IllegalStateException("Invalid MQTT broker address " + brokerUri, e);
    }
    client.setCallback(new Callback());
  }

  /** Starts connecting in the background. */
  public void start() {
    running = true;
    connector.execute(this::connect);
  }

  /** Stops trying and closes the connection. */
  public void stop() {
    running = false;
    connector.shutdownNow();
    try {
      if (client.isConnected()) {
        client.disconnect();
      }
      client.close();
    } catch (MqttException e) {
      LOG.warn("Could not close the MQTT connection subscribed to {}", topicFilter, e);
    }
  }

  /** Waits until the first subscription to the topic filter is in place. */
  public boolean awaitSubscribed(long timeout, TimeUnit unit) throws InterruptedException {
    return firstSubscription.await(timeout, unit);
  }

  /** Publishes the text at least once, not retained. */
  public void publish(String topic, String payload) throws MqttException {
    client.publish(topic, payload.getBytes(StandardCharsets.UTF_8), QOS_AT_LEAST_ONCE, false);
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
      LOG.warn("MQTT broker not reachable for {} ({}); trying again", topicFilter, e.getMessage());
      connector.schedule(this::connect, RETRY_SECONDS, TimeUnit.SECONDS);
    }
  }

  private void subscribe() {
    try {
      client.subscribe(topicFilter, QOS_AT_LEAST_ONCE);
      firstSubscription.countDown();
      LOG.info("Subscribed to {}", topicFilter);
    } catch (MqttException e) {
      LOG.warn("Could not subscribe to {}; trying again", topicFilter, e);
      connector.schedule(this::subscribe, RETRY_SECONDS, TimeUnit.SECONDS);
    }
  }

  private final class Callback implements MqttCallbackExtended {

    @Override
    public void connectComplete(boolean reconnect, String serverUri) {
      // A blocking call must not run on Paho's callback thread.
      connector.execute(MqttConnection.this::subscribe);
    }

    @Override
    public void connectionLost(Throwable cause) {
      LOG.warn("Lost the MQTT connection subscribed to {}; reconnecting", topicFilter, cause);
    }

    @Override
    public void messageArrived(String topic, MqttMessage message) {
      try {
        handler.accept(topic, new String(message.getPayload(), StandardCharsets.UTF_8));
      } catch (RuntimeException e) {
        LOG.warn("Dropping a message on {}", topic, e);
      }
    }

    @Override
    public void deliveryComplete(IMqttDeliveryToken token) {
      // Nothing to do: QoS 1 is enough, and commands are confirmed by the boat's response.
    }
  }
}
