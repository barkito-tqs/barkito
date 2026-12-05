package pt.ua.tqs.barkito.telemetry.adapter.simulator;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import pt.ua.tqs.barkito.telemetry.port.TelemetrySource;

/**
 * An in-process {@link TelemetrySource}: whatever is published is delivered synchronously to every
 * subscriber. It stands in for the fleet telemetry simulator when MQTT is off (tests, a backend run
 * without a broker).
 */
@Component
@ConditionalOnProperty(name = "barkito.mqtt.enabled", havingValue = "false", matchIfMissing = true)
public class SimulatedTelemetrySource implements TelemetrySource {

  private final List<Consumer<String>> subscribers = new CopyOnWriteArrayList<>();

  @Override
  public void subscribe(Consumer<String> payload) {
    subscribers.add(payload);
  }

  /** Delivers the payload to every subscriber. */
  public void publish(String payload) {
    subscribers.forEach(subscriber -> subscriber.accept(payload));
  }
}
