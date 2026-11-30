package pt.ua.tqs.barkito.trips.application;

/** A reservation broke a business rule about the customer or the time (BR1, BR2, BR6, BR9). */
public class ReservationRefusedException extends RuntimeException {

  private final String rule;

  public ReservationRefusedException(String rule, String message) {
    super(message);
    this.rule = rule;
  }

  public String rule() {
    return rule;
  }
}
