package pt.ua.tqs.barkito.fleet.models;

/**
 * Boat types of the fleet: Standard carries up to 5 people, XL up to 10 (BR4). Each type has the
 * minimum age of its driver (BR1) and the price of a minute of reservation hold, in cents (BR8).
 */
public enum BoatType {
  STANDARD(18, 25),
  XL(21, 50);

  private final int minimumAge;
  private final int holdCentsPerMinute;

  BoatType(int minimumAge, int holdCentsPerMinute) {
    this.minimumAge = minimumAge;
    this.holdCentsPerMinute = holdCentsPerMinute;
  }

  public int holdCentsPerMinute() {
    return holdCentsPerMinute;
  }

  public int minimumAge() {
    return minimumAge;
  }
}
