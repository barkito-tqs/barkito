package pt.ua.tqs.barkito.bdd;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import pt.ua.tqs.barkito.trips.port.AbandonWarningNotice;
import pt.ua.tqs.barkito.trips.port.LowBatteryNotice;
import pt.ua.tqs.barkito.trips.port.OvertimeWarningNotice;
import pt.ua.tqs.barkito.trips.port.TripEndedNotice;
import pt.ua.tqs.barkito.trips.port.TripNotifier;

/**
 * Keeps the notices sent to the end users instead of pushing them over WebSocket, so the scenarios
 * can check them. A scenario looks only for the notices sent to its own end user.
 */
public class RecordingTripNotifier implements TripNotifier {

  /** A notice and the end user it was sent to. */
  public record Sent(String customerId, OvertimeWarningNotice notice) {}

  /** A low-battery warning and the end user it was sent to (BR7). */
  public record SentLowBattery(String customerId, LowBatteryNotice notice) {}

  /** A trip-ended notice and the end user it was sent to (BR16). */
  public record SentTripEnded(String customerId, TripEndedNotice notice) {}

  /** An abandon-warning notice and the end user it was sent to (BR15). */
  public record SentAbandonWarning(String customerId, AbandonWarningNotice notice) {}

  private final List<Sent> sent = new CopyOnWriteArrayList<>();
  private final List<SentLowBattery> lowBattery = new CopyOnWriteArrayList<>();
  private final List<SentTripEnded> tripEnded = new CopyOnWriteArrayList<>();
  private final List<SentAbandonWarning> abandonWarnings = new CopyOnWriteArrayList<>();

  @Override
  public void overtimeWarning(String customerId, OvertimeWarningNotice notice) {
    sent.add(new Sent(customerId, notice));
  }

  @Override
  public void lowBatteryWarning(String customerId, LowBatteryNotice notice) {
    lowBattery.add(new SentLowBattery(customerId, notice));
  }

  @Override
  public void tripEnded(String customerId, TripEndedNotice notice) {
    tripEnded.add(new SentTripEnded(customerId, notice));
  }

  @Override
  public void abandonWarning(String customerId, AbandonWarningNotice notice) {
    abandonWarnings.add(new SentAbandonWarning(customerId, notice));
  }

  public List<SentLowBattery> lowBattery() {
    return List.copyOf(lowBattery);
  }

  public List<Sent> sent() {
    return List.copyOf(sent);
  }

  public List<SentTripEnded> tripEnded() {
    return List.copyOf(tripEnded);
  }

  public List<SentAbandonWarning> abandonWarnings() {
    return List.copyOf(abandonWarnings);
  }

  public void clear() {
    sent.clear();
    lowBattery.clear();
    tripEnded.clear();
    abandonWarnings.clear();
  }
}
