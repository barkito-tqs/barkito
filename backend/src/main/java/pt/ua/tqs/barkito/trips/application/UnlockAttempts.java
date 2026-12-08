package pt.ua.tqs.barkito.trips.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * US-12: limits how many invalid unlock codes an account may type, so the six digits of a boat
 * cannot be guessed by trying them all: after {@link #MAX_INVALID_CODES} codes that match no boat
 * within {@link #WINDOW}, the account waits until the oldest of them leaves the window. Valid codes
 * do not count, whatever else refuses them.
 *
 * <p>The attempts are kept in memory: the backend runs as one instance, and a restart only clears
 * the count early. Several instances would need a shared store.
 */
@Component
public class UnlockAttempts {

  /** How many invalid codes an account may type within {@link #WINDOW}. */
  public static final int MAX_INVALID_CODES = 5;

  /** How far back the invalid codes count. */
  public static final Duration WINDOW = Duration.ofMinutes(10);

  private final Map<String, Deque<Instant>> invalidCodes = new ConcurrentHashMap<>();
  private final Clock clock;

  public UnlockAttempts(Clock clock) {
    this.clock = clock;
  }

  /**
   * @throws TooManyUnlockAttemptsException when the account typed {@link #MAX_INVALID_CODES}
   *     invalid codes within {@link #WINDOW}
   */
  public void requireCanTry(String customerId) {
    Deque<Instant> recent = invalidCodes.computeIfPresent(customerId, (id, times) -> recent(times));
    if (recent != null && recent.size() >= MAX_INVALID_CODES) {
      throw new TooManyUnlockAttemptsException();
    }
  }

  /** The account typed a code that matches no boat. */
  public void recordInvalidCode(String customerId) {
    invalidCodes.compute(
        customerId,
        (id, times) -> {
          Deque<Instant> kept = times == null ? null : recent(times);
          if (kept == null) {
            kept = new ArrayDeque<>();
          }
          kept.addLast(clock.instant());
          return kept;
        });
  }

  /** Drops the attempts older than the window; an empty history is removed from the map. */
  private Deque<Instant> recent(Deque<Instant> times) {
    Instant oldestThatCounts = clock.instant().minus(WINDOW);
    while (!times.isEmpty() && !times.peekFirst().isAfter(oldestThatCounts)) {
      times.removeFirst();
    }
    return times.isEmpty() ? null : times;
  }
}
