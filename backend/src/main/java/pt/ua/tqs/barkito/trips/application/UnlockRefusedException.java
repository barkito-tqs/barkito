package pt.ua.tqs.barkito.trips.application;

/** An unlock broke a business rule about the customer, the passengers or the time (BR1–BR6). */
public class UnlockRefusedException extends RuntimeException {

  private final String rule;

  public UnlockRefusedException(String rule, String message) {
    super(message);
    this.rule = rule;
  }

  public String rule() {
    return rule;
  }
}
