package pt.ua.tqs.barkito.trips.application;

import java.util.UUID;

/** No reservation with this id belongs to the customer; another customer's is not revealed. */
public class ReservationNotFoundException extends RuntimeException {

  public ReservationNotFoundException(UUID id) {
    super("Reservation %s was not found.".formatted(id));
  }
}
