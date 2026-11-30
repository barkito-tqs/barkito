package pt.ua.tqs.barkito.trips.models;

import java.util.UUID;

/**
 * BR8: a reservation cannot be unlocked from 15 min 00 s of hold on. The reservation has already
 * expired when this is thrown, so the caller must keep that change: saving it before rethrowing, or
 * with {@code noRollbackFor} on its transaction.
 */
public class ReservationExpiredException extends RuntimeException {

  public ReservationExpiredException(UUID reservationId) {
    super("Reservation %s expired before it was unlocked.".formatted(reservationId));
  }
}
