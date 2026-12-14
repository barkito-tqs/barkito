package pt.ua.tqs.barkito.fleet.models;

/**
 * Boat types of the fleet: Standard carries up to 5 people, XL up to 10 (BR4). Each type has the
 * price of a minute of reservation hold, in cents (BR8), and the deposit held on the card for each
 * trip, in cents (BR13), and the price of a trip: an unlock fee plus a price per started minute, in
 * cents (BR11), and the price of each minute of overtime past the maximum trip duration, in cents
 * (BR12), and the recovery fee an abandoned boat of this type pays, in cents (BR15).
 */
public enum BoatType {
  STANDARD(5, 25, 3000, 100, 50, 75, 2000),
  XL(10, 50, 6000, 200, 100, 150, 4000);

  private final int capacity;
  private final int holdCentsPerMinute;
  private final int depositCents;
  private final int unlockFeeCents;
  private final int tripCentsPerMinute;
  private final int overtimeCentsPerMinute;
  private final int recoveryFeeCents;

  BoatType(
      int capacity,
      int holdCentsPerMinute,
      int depositCents,
      int unlockFeeCents,
      int tripCentsPerMinute,
      int overtimeCentsPerMinute,
      int recoveryFeeCents) {
    this.capacity = capacity;
    this.holdCentsPerMinute = holdCentsPerMinute;
    this.depositCents = depositCents;
    this.unlockFeeCents = unlockFeeCents;
    this.tripCentsPerMinute = tripCentsPerMinute;
    this.overtimeCentsPerMinute = overtimeCentsPerMinute;
    this.recoveryFeeCents = recoveryFeeCents;
  }

  /** BR11: the fixed part of the price of a trip of this type. */
  public int unlockFeeCents() {
    return unlockFeeCents;
  }

  /** BR11: the price of each started minute of a trip of this type. */
  public int tripCentsPerMinute() {
    return tripCentsPerMinute;
  }

  /** BR12: the price of each started minute past the maximum duration of a trip of this type. */
  public int overtimeCentsPerMinute() {
    return overtimeCentsPerMinute;
  }

  /** BR13: the deposit authorised on the card when a trip of this type starts. */
  public int depositCents() {
    return depositCents;
  }

  public int holdCentsPerMinute() {
    return holdCentsPerMinute;
  }

  /** BR4: the most people the boat carries, driver included. */
  public int capacity() {
    return capacity;
  }

  /**
   * BR15: the recovery fee a boat of this type pays when its trip ends abandoned outside a dock.
   */
  public int recoveryFeeCents() {
    return recoveryFeeCents;
  }
}
