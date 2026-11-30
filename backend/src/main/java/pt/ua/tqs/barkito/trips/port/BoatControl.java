package pt.ua.tqs.barkito.trips.port;

/** The commands Barkito sends to a boat, addressed by its code. */
public interface BoatControl {

  /** Locks the boat at the end of a trip (US-13). Repeating it leaves the boat locked. */
  void lock(String boatCode);
}
