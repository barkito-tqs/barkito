package pt.ua.tqs.barkito.trips.adapter.simulator;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import pt.ua.tqs.barkito.trips.port.BoatControl;

/** Stands in for the boats' control units until the fleet has real ones: it remembers the locks. */
@Component
public class SimulatedBoatControl implements BoatControl {

  private static final Logger LOG = LoggerFactory.getLogger(SimulatedBoatControl.class);

  private final Set<String> locked = ConcurrentHashMap.newKeySet();

  @Override
  public void lock(String boatCode) {
    locked.add(boatCode);
    LOG.info("Lock command sent to {}", boatCode);
  }

  /** Whether a lock command reached the boat. */
  public boolean isLocked(String boatCode) {
    return locked.contains(boatCode);
  }
}
