package pt.ua.tqs.barkito.fleet.models;

import java.util.UUID;

/** Docks for tests that only need a dock to exist. */
public final class TestDocks {

  /** A location on the canals of Ria Nova. */
  public static final Position CANAL = new Position(40.6405, -8.6538);

  private TestDocks() {}

  public static Dock dock(String name) {
    return new Dock(UUID.randomUUID(), name, null, CANAL);
  }

  /**
   * A dock whose name is the given one plus a random suffix, for tests that store docks in the
   * database shared by every test, where names are unique and may already be taken.
   */
  public static Dock uniqueDock(String name) {
    return dock(name + " #" + UUID.randomUUID().toString().substring(0, 8));
  }
}
