package pt.ua.tqs.barkito.fleet.models;

/**
 * Boat types of the fleet: Standard carries up to 5 people, XL up to 10 (BR4). Each type has the
 * minimum age of its driver (BR1), the price of a minute of reservation hold, in cents (BR8), and
 * the deposit held on the card for each trip, in cents (BR13).
 */
public enum BoatType {
  STANDARD(18, 25, 3000),
  XL(21, 50, 6000);

  private final int minimumAge;
  private final int holdCentsPerMinute;
  private final int depositCents;

  BoatType(int minimumAge, int holdCentsPerMinute, int depositCents) {
    this.minimumAge = minimumAge;
    this.holdCentsPerMinute = holdCentsPerMinute;
    this.depositCents = depositCents;
  }

  /** BR13: the deposit authorised on the card when a trip of this type starts. */
  public int depositCents() {
    return depositCents;
  }

  public int holdCentsPerMinute() {
    return holdCentsPerMinute;
  }

  public int minimumAge() {
    return minimumAge;
  }
}
