package pt.ua.tqs.barkito.bdd;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import pt.ua.tqs.barkito.trips.port.OvertimeWarningNotice;
import pt.ua.tqs.barkito.trips.port.TripNotifier;

/**
 * Keeps the notices sent to the end users instead of pushing them over WebSocket, so the scenarios
 * can check them. A scenario looks only for the notices sent to its own end user.
 */
public class RecordingTripNotifier implements TripNotifier {

  /** A notice and the end user it was sent to. */
  public record Sent(String customerId, OvertimeWarningNotice notice) {}

  private final List<Sent> sent = new CopyOnWriteArrayList<>();

  @Override
  public void overtimeWarning(String customerId, OvertimeWarningNotice notice) {
    sent.add(new Sent(customerId, notice));
  }

  public List<Sent> sent() {
    return List.copyOf(sent);
  }

  public void clear() {
    sent.clear();
  }
}
