package pt.ua.tqs.barkito.telemetry.adapter.mqtt;

import jakarta.annotation.PreDestroy;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import pt.ua.tqs.barkito.mqtt.MqttConnection;
import pt.ua.tqs.barkito.telemetry.port.TelemetrySource;

/**
 * Telemetry from the fleet telemetry simulator over MQTT: every message on {@code
 * fleet/{fleetId}/vehicles/+/telemetry} is handed to the subscribers as JSON text.
 */
@Component
@ConditionalOnProperty(name = "barkito.mqtt.enabled", havingValue = "true")
public class MqttTelemetrySource implements TelemetrySource {

  private final List<Consumer<String>> subscribers = new CopyOnWriteArrayList<>();
  private final MqttConnection connection;

  public MqttTelemetrySource(
      @Value("${barkito.mqtt.uri}") String brokerUri,
      @Value("${barkito.mqtt.fleet-id}") String fleetId) {
    this.connection =
        new MqttConnection(
            brokerUri,
            "barkito-telemetry-",
            "fleet/%s/vehicles/+/telemetry".formatted(fleetId),
            (topic, payload) -> subscribers.forEach(subscriber -> subscriber.accept(payload)));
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
    connection.start();
  }

  @PreDestroy
  public void stop() {
    connection.stop();
  }

  /** Waits until the first subscription to the telemetry topic is in place. */
  public boolean awaitSubscribed(long timeout, TimeUnit unit) throws InterruptedException {
    return connection.awaitSubscribed(timeout, unit);
  }
}
