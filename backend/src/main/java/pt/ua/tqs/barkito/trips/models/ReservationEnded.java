package pt.ua.tqs.barkito.trips.models;

import java.time.Instant;
import java.util.UUID;
import pt.ua.tqs.barkito.fleet.models.BoatType;

/**
 * Published when a reservation ends without becoming a trip (US-11), after it is stored. Payments
 * (BRK-57) charges the hold fee to the customer's saved card; a fee of 0 (BR10) needs no charge.
 *
 * <p>It is published synchronously, inside the transaction that ends the reservation; after a fault
 * (BR10) that is the transaction of the boat's telemetry reading. A listener must therefore never
 * block or call slow services such as the payment gateway in the publishing thread: it hands the
 * work off, for example with Spring's {@code @Async}, so the fleet and telemetry never wait for a
 * charge.
 */
public record ReservationEnded(
    UUID reservationId,
    String customerId,
    UUID boatId,
    BoatType boatType,
    ReservationEndReason endReason,
    int holdFeeCents,
    Instant endedAt) {

  public static ReservationEnded of(Reservation ended) {
    return new ReservationEnded(
        ended.id(),
        ended.customerId(),
        ended.boatId(),
        ended.boatType(),
        ended.endReason(),
        ended.holdFeeCents(),
        ended.endedAt());
  }
}
