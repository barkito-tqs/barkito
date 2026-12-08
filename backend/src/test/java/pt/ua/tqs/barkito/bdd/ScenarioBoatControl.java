package pt.ua.tqs.barkito.bdd;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import pt.ua.tqs.barkito.trips.adapter.simulator.SimulatedBoatControl;
import pt.ua.tqs.barkito.trips.port.BoatCommandTimeoutException;
import pt.ua.tqs.barkito.trips.port.BoatControl;

/**
 * The boats as the scenarios see them: every command reaches the {@link SimulatedBoatControl},
 * which remembers the locks, and the unlocks are recorded. A scenario can make a boat stop
 * answering the unlock command (US-12).
 */
public class ScenarioBoatControl implements BoatControl {

  private final SimulatedBoatControl boats;
  private final List<String> unlocked = new CopyOnWriteArrayList<>();
  private final List<String> silent = new CopyOnWriteArrayList<>();

  public ScenarioBoatControl(SimulatedBoatControl boats) {
    this.boats = boats;
  }

  @Override
  public void lock(String boatCode) {
    boats.lock(boatCode);
  }

  @Override
  public void unlock(String boatCode) {
    if (silent.contains(boatCode)) {
      throw new BoatCommandTimeoutException(boatCode, "unlock");
    }
    boats.unlock(boatCode);
    unlocked.add(boatCode);
  }

  /** The boat stops answering the unlock command until {@link #reset()}. */
  public void stopAnswering(String boatCode) {
    silent.add(boatCode);
  }

  /** The boat codes an unlock command reached, in order. */
  public List<String> unlocked() {
    return List.copyOf(unlocked);
  }

  public void reset() {
    unlocked.clear();
    silent.clear();
  }
}
