package pt.ua.tqs.barkito.bdd;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

/**
 * A clock the scenarios can set ("it is 10:00"). Unset, it follows the system clock, so scenarios
 * that do not set the time see the real one.
 */
public class TestClock extends Clock {

  private final ZoneId zone;
  private volatile Instant fixed;

  public TestClock(ZoneId zone) {
    this.zone = zone;
  }

  public void set(Instant instant) {
    fixed = instant;
  }

  public void reset() {
    fixed = null;
  }

  @Override
  public ZoneId getZone() {
    return zone;
  }

  @Override
  public Clock withZone(ZoneId otherZone) {
    return Clock.system(otherZone);
  }

  @Override
  public Instant instant() {
    Instant now = fixed;
    return now != null ? now : Instant.now();
  }
}
