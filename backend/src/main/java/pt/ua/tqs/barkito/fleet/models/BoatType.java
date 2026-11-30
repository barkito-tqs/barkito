package pt.ua.tqs.barkito.fleet.models;

/** Boat types of the fleet: Standard carries up to 5 people, XL up to 10 (BR4). */
public enum BoatType {
  STANDARD(18),
  XL(21);

  private final int minimumAge;

  BoatType(int minimumAge) {
    this.minimumAge = minimumAge;
  }

  public int minimumAge() {
    return minimumAge;
  }
}
