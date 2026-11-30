package pt.ua.tqs.barkito.trips.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.trips.models.Reservation;
import pt.ua.tqs.barkito.trips.models.ReservationStatus;

class InMemoryReservationRepositoryTest {

  private static final Instant TEN_O_CLOCK = Instant.parse("2026-12-01T10:00:00Z");

  private final InMemoryReservationRepository reservations = new InMemoryReservationRepository();

  @Test
  void aSavedReservationIsTheActiveOneOfItsCustomer() {
    Reservation reservation =
        Reservation.start("ana", UUID.randomUUID(), BoatType.STANDARD, TEN_O_CLOCK);

    reservations.save(reservation);

    assertThat(reservations.findActiveByCustomer("ana")).contains(reservation);
  }

  @Test
  void onlyAnActiveReservationOfTheSameCustomerIsTheActiveOne() {
    reservations.save(ended("ana", ReservationStatus.CANCELLED, "2026-12-01T09:05:00Z"));
    reservations.save(ended("ana", ReservationStatus.EXPIRED, "2026-12-01T09:15:00Z"));
    reservations.save(ended("ana", ReservationStatus.CONVERTED, "2026-12-01T09:20:00Z"));
    reservations.save(Reservation.start("rui", UUID.randomUUID(), BoatType.XL, TEN_O_CLOCK));

    assertThat(reservations.findActiveByCustomer("ana")).isEmpty();
  }

  @Test
  void listsTheExpiredReservationsOfACustomerFromTheMostRecent() {
    Reservation morning = ended("ana", ReservationStatus.EXPIRED, "2026-12-01T09:15:00Z");
    Reservation noon = ended("ana", ReservationStatus.EXPIRED, "2026-12-01T12:15:00Z");
    reservations.save(morning);
    reservations.save(noon);
    reservations.save(ended("ana", ReservationStatus.CANCELLED, "2026-12-01T10:05:00Z"));
    reservations.save(ended("rui", ReservationStatus.EXPIRED, "2026-12-01T11:15:00Z"));

    assertThat(reservations.findExpiredByCustomer("ana")).containsExactly(noon, morning);
  }

  private static Reservation ended(String customer, ReservationStatus status, String endedAt) {
    Instant end = Instant.parse(endedAt);
    return new Reservation(
        UUID.randomUUID(),
        customer,
        UUID.randomUUID(),
        BoatType.STANDARD,
        status,
        end.minus(Reservation.HOLD),
        end,
        null,
        null);
  }
}
