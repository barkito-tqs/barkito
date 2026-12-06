package pt.ua.tqs.barkito.trips.models;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import pt.ua.tqs.barkito.fleet.models.BoatType;

class TripTest {

  private static final Instant UNLOCKED = Instant.parse("2026-11-30T10:00:00Z");
  private static final UUID BERTH = UUID.randomUUID();
  private static final int MAX_MINUTES = 90;

  private static Trip aTrip() {
    return Trip.start("user-1", UUID.randomUUID(), BoatType.STANDARD, UNLOCKED, MAX_MINUTES);
  }

  @Test
  void aNewTripIsInProgress() {
    Trip trip = aTrip();

    assertThat(trip.status()).isEqualTo(TripStatus.IN_PROGRESS);
    assertThat(trip.startedAt()).isEqualTo(UNLOCKED);
    assertThat(trip.endedAt()).isNull();
  }

  @Test
  void endingATripChargesItsPriceAndRecordsTheBerth() {
    Trip trip = aTrip();
    Instant ended = UNLOCKED.plus(Duration.ofMinutes(12).plusSeconds(20));

    trip.end(BERTH, ended, TripPrice.NO_HOLD_FEE);

    assertThat(trip.status()).isEqualTo(TripStatus.ENDED);
    assertThat(trip.endedAt()).isEqualTo(ended);
    assertThat(trip.endBerthId()).isEqualTo(BERTH);
    assertThat(trip.priceCents()).isEqualTo(750);
  }

  @Test
  void endingATripStoresItsPriceBreakdown() {
    Trip trip = aTrip();

    trip.end(BERTH, UNLOCKED.plus(Duration.ofMinutes(95)), TripPrice.NO_HOLD_FEE);

    assertThat(trip.price()).contains(new TripPrice(100, 90, 4500, 5, 375, 0));
    assertThat(trip.priceCents()).isEqualTo(4975);
  }

  @Test
  void aNewTripKeepsItsMaximum() {
    Trip trip = Trip.start("user-1", UUID.randomUUID(), BoatType.STANDARD, UNLOCKED, 60);

    assertThat(trip.maxMinutes()).isEqualTo(60);
    assertThat(trip.price()).isEmpty();
  }

  @Test
  void aTripEndsOnlyOnce() {
    Trip trip = aTrip();
    trip.end(BERTH, UNLOCKED.plusSeconds(60), TripPrice.NO_HOLD_FEE);

    assertThatThrownBy(() -> trip.end(BERTH, UNLOCKED.plusSeconds(120), TripPrice.NO_HOLD_FEE))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void aTripFromAReservationAddsItsHoldFeeToThePrice() {
    Reservation reservation =
        Reservation.start("user-1", UUID.randomUUID(), BoatType.STANDARD, UNLOCKED);
    Instant unlocked = UNLOCKED.plus(Duration.ofMinutes(4).plusSeconds(20));
    reservation.convert(unlocked);
    Trip trip = Trip.start(reservation, unlocked, MAX_MINUTES);

    trip.end(
        BERTH, unlocked.plus(Duration.ofMinutes(12).plusSeconds(20)), reservation.holdFeeCents());

    assertThat(trip.reservationId()).contains(reservation.id());
    assertThat(trip.priceCents()).isEqualTo(875);
  }

  @Test
  void onlyAConvertedReservationStartsATrip() {
    Reservation active =
        Reservation.start("user-1", UUID.randomUUID(), BoatType.STANDARD, UNLOCKED);

    assertThatThrownBy(() -> Trip.start(active, UNLOCKED, MAX_MINUTES))
        .isInstanceOf(IllegalStateException.class);
  }
}
