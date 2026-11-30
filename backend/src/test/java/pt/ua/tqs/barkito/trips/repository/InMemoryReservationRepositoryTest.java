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

  @Test
  void replaceSucceedsOnlyFromTheExpectedValue() {
    Reservation active =
        reservations.save(
            Reservation.start("ana", UUID.randomUUID(), BoatType.STANDARD, TEN_O_CLOCK));
    Reservation cancelled = active.cancel(TEN_O_CLOCK.plusSeconds(90));
    Reservation expired = active.expire();

    assertThat(reservations.replace(active, cancelled)).isTrue();
    assertThat(reservations.replace(active, expired)).isFalse();
    assertThat(reservations.findLatestByCustomer("ana")).contains(cancelled);
  }

  @Test
  void deleteRemovesTheReservation() {
    Reservation active =
        reservations.save(
            Reservation.start("ana", UUID.randomUUID(), BoatType.STANDARD, TEN_O_CLOCK));

    reservations.delete(active.id());

    assertThat(reservations.findActiveByCustomer("ana")).isEmpty();
    assertThat(reservations.findLatestByCustomer("ana")).isEmpty();
  }

  @Test
  void findsTheActiveReservationsOfABoatAndOfTheFleet() {
    UUID boat = UUID.randomUUID();
    Reservation onBoat =
        reservations.save(Reservation.start("ana", boat, BoatType.XL, TEN_O_CLOCK));
    Reservation other =
        reservations.save(Reservation.start("rui", UUID.randomUUID(), BoatType.XL, TEN_O_CLOCK));
    reservations.save(ended("rita", ReservationStatus.CANCELLED, "2026-12-01T09:05:00Z"));

    assertThat(reservations.findActiveByBoat(boat)).containsExactly(onBoat);
    assertThat(reservations.findActive()).containsExactlyInAnyOrder(onBoat, other);
  }

  @Test
  void findsTheLatestReservationOfACustomerInAnyState() {
    reservations.save(ended("ana", ReservationStatus.EXPIRED, "2026-12-01T09:15:00Z"));
    Reservation later = ended("ana", ReservationStatus.CANCELLED, "2026-12-01T10:05:00Z");
    reservations.save(later);
    reservations.save(ended("rui", ReservationStatus.CANCELLED, "2026-12-01T11:05:00Z"));

    assertThat(reservations.findLatestByCustomer("ana")).contains(later);
  }

  @Test
  void findsAReservationById() {
    Reservation active =
        reservations.save(
            Reservation.start("ana", UUID.randomUUID(), BoatType.STANDARD, TEN_O_CLOCK));

    assertThat(reservations.findById(active.id())).contains(active);
    assertThat(reservations.findById(UUID.randomUUID())).isEmpty();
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
