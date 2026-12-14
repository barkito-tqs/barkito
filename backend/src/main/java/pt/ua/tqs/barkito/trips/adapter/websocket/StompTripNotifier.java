package pt.ua.tqs.barkito.trips.adapter.websocket;

import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import pt.ua.tqs.barkito.trips.port.AbandonWarningNotice;
import pt.ua.tqs.barkito.trips.port.LowBatteryNotice;
import pt.ua.tqs.barkito.trips.port.OvertimeWarningNotice;
import pt.ua.tqs.barkito.trips.port.TripEndedNotice;
import pt.ua.tqs.barkito.trips.port.TripNotifier;

/**
 * Sends the trip notices to the STOMP user destination {@code /user}{@value #NOTICES} of the end
 * user, whose session is named after the subject of their token.
 */
@Component
class StompTripNotifier implements TripNotifier {

  /** Only end users may subscribe to it (accounts' STOMP security). */
  static final String NOTICES = "/queue/notices";

  private final SimpMessagingTemplate messages;

  StompTripNotifier(SimpMessagingTemplate messages) {
    this.messages = messages;
  }

  @Override
  public void overtimeWarning(String customerId, OvertimeWarningNotice notice) {
    messages.convertAndSendToUser(customerId, NOTICES, notice);
  }

  @Override
  public void lowBatteryWarning(String customerId, LowBatteryNotice notice) {
    messages.convertAndSendToUser(customerId, NOTICES, notice);
  }

  @Override
  public void tripEnded(String customerId, TripEndedNotice notice) {
    messages.convertAndSendToUser(customerId, NOTICES, notice);
  }

  @Override
  public void abandonWarning(String customerId, AbandonWarningNotice notice) {
    messages.convertAndSendToUser(customerId, NOTICES, notice);
  }
}
