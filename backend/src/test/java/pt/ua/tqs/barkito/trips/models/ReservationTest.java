package pt.ua.tqs.barkito.trips.models;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import pt.ua.tqs.barkito.fleet.models.BoatType;

class ReservationTest {

  private static final Instant TEN_O_CLOCK = Instant.parse("2026-12-01T10:00:00Z");

  @Test
  void aNewReservationIsActiveAndHoldsTheBoatFor15Minutes() {
    UUID boat = UUID.randomUUID();

    Reservation reservation = Reservation.start("ana", boat, BoatType.STANDARD, TEN_O_CLOCK);

    assertThat(reservation.status()).isEqualTo(ReservationStatus.ACTIVE);
    assertThat(reservation.customerId()).isEqualTo("ana");
    assertThat(reservation.boatId()).isEqualTo(boat);
    assertThat(reservation.boatType()).isEqualTo(BoatType.STANDARD);
    assertThat(reservation.startedAt()).isEqualTo(TEN_O_CLOCK);
    assertThat(reservation.expiresAt()).isEqualTo(Instant.parse("2026-12-01T10:15:00Z"));
    assertThat(reservation.endedAt()).isNull();
  }

  @Test
  void aReservationNeedsAllItsFieldsButTheEnd() {
    UUID id = UUID.randomUUID();
    UUID boat = UUID.randomUUID();
    ReservationStatus active = ReservationStatus.ACTIVE;
    BoatType standard = BoatType.STANDARD;

    assertThatNullPointerException()
        .isThrownBy(() -> new Reservation(null, "ana", boat, standard, active, TEN_O_CLOCK, null));
    assertThatNullPointerException()
        .isThrownBy(() -> new Reservation(id, null, boat, standard, active, TEN_O_CLOCK, null));
    assertThatNullPointerException()
        .isThrownBy(() -> new Reservation(id, "ana", null, standard, active, TEN_O_CLOCK, null));
    assertThatNullPointerException()
        .isThrownBy(() -> new Reservation(id, "ana", boat, null, active, TEN_O_CLOCK, null));
    assertThatNullPointerException()
        .isThrownBy(() -> new Reservation(id, "ana", boat, standard, null, TEN_O_CLOCK, null));
    assertThatNullPointerException()
        .isThrownBy(() -> new Reservation(id, "ana", boat, standard, active, null, null));
  }
}
