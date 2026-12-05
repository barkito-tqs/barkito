package pt.ua.tqs.barkito.trips.adapter.simulator;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import pt.ua.tqs.barkito.trips.port.BoatControl;

/**
 * Stands in for the boats when MQTT is off (tests, a backend run without a broker): every command
 * succeeds, and it remembers which boats are locked.
 */
@Component
@ConditionalOnProperty(name = "barkito.mqtt.enabled", havingValue = "false", matchIfMissing = true)
public class SimulatedBoatControl implements BoatControl {

  private static final Logger LOG = LoggerFactory.getLogger(SimulatedBoatControl.class);

  private final Set<String> locked = ConcurrentHashMap.newKeySet();

  @Override
  public void lock(String boatCode) {
    locked.add(boatCode);
    LOG.info("Lock command sent to {}", boatCode);
  }

  @Override
  public void unlock(String boatCode) {
    locked.remove(boatCode);
    LOG.info("Unlock command sent to {}", boatCode);
  }

  /** Whether a lock command reached the boat, and no unlock came after it. */
  public boolean isLocked(String boatCode) {
    return locked.contains(boatCode);
  }
}
