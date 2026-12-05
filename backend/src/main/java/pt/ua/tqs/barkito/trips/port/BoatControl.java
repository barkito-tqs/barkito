package pt.ua.tqs.barkito.trips.port;

/**
 * The commands Barkito sends to a boat, addressed by its code. Each waits for the boat's answer:
 * repeating one leaves the boat as it is, so a caller may retry after a timeout.
 *
 * @see BoatCommandRejectedException
 * @see BoatCommandTimeoutException
 */
public interface BoatControl {

  /** Locks the boat at the end of a trip (US-13). */
  void lock(String boatCode);

  /** Unlocks the boat at the start of a trip (US-12). */
  void unlock(String boatCode);
}
