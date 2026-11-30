package pt.ua.tqs.barkito.trips.models;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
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
        .isThrownBy(
            () ->
                new Reservation(
                    null, "ana", boat, standard, active, TEN_O_CLOCK, null, null, null));
    assertThatNullPointerException()
        .isThrownBy(
            () -> new Reservation(id, null, boat, standard, active, TEN_O_CLOCK, null, null, null));
    assertThatNullPointerException()
        .isThrownBy(
            () ->
                new Reservation(id, "ana", null, standard, active, TEN_O_CLOCK, null, null, null));
    assertThatNullPointerException()
        .isThrownBy(
            () -> new Reservation(id, "ana", boat, null, active, TEN_O_CLOCK, null, null, null));
    assertThatNullPointerException()
        .isThrownBy(
            () -> new Reservation(id, "ana", boat, standard, null, TEN_O_CLOCK, null, null, null));
    assertThatNullPointerException()
        .isThrownBy(
            () -> new Reservation(id, "ana", boat, standard, active, null, null, null, null));
  }

  private static Reservation reserved(BoatType type) {
    return Reservation.start("ana", UUID.randomUUID(), type, TEN_O_CLOCK);
  }

  @Test
  void cancellingChargesTheStartedMinutes() {
    Instant now = TEN_O_CLOCK.plus(Duration.ofMinutes(4).plusSeconds(20));

    Reservation cancelled = reserved(BoatType.STANDARD).cancel(now);

    assertThat(cancelled.status()).isEqualTo(ReservationStatus.CANCELLED);
    assertThat(cancelled.endReason()).isEqualTo(ReservationEndReason.CANCELLED_BY_USER);
    assertThat(cancelled.holdFeeCents()).isEqualTo(125);
    assertThat(cancelled.endedAt()).isEqualTo(now);
  }

  @Test
  void cancellingAtTheExpiryExpiresInstead() {
    Reservation reservation = reserved(BoatType.STANDARD);

    Reservation ended = reservation.cancel(reservation.expiresAt());

    assertThat(ended.status()).isEqualTo(ReservationStatus.EXPIRED);
    assertThat(ended.endReason()).isEqualTo(ReservationEndReason.EXPIRED);
    assertThat(ended.holdFeeCents()).isEqualTo(375);
    assertThat(ended.endedAt()).isEqualTo(reservation.expiresAt());
  }

  @Test
  void expiringChargesTheMaximumAndEndsAtTheExpiry() {
    Reservation reservation = reserved(BoatType.XL);

    Reservation expired = reservation.expire();

    assertThat(expired.status()).isEqualTo(ReservationStatus.EXPIRED);
    assertThat(expired.holdFeeCents()).isEqualTo(750);
    assertThat(expired.endedAt()).isEqualTo(reservation.expiresAt());
  }

  @Test
  void aFaultCancelsWithNoFee() {
    Instant now = TEN_O_CLOCK.plus(Duration.ofMinutes(7));

    Reservation cancelled = reserved(BoatType.XL).cancelForFault(now);

    assertThat(cancelled.status()).isEqualTo(ReservationStatus.CANCELLED);
    assertThat(cancelled.endReason()).isEqualTo(ReservationEndReason.BOAT_FAULT);
    assertThat(cancelled.holdFeeCents()).isZero();
    assertThat(cancelled.endedAt()).isEqualTo(now);
  }

  @Test
  void anEndedReservationCannotEndAgain() {
    Reservation cancelled = reserved(BoatType.STANDARD).cancel(TEN_O_CLOCK.plusSeconds(30));

    assertThatThrownBy(() -> cancelled.cancel(TEN_O_CLOCK.plusSeconds(60)))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(cancelled::expire).isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> cancelled.cancelForFault(TEN_O_CLOCK.plusSeconds(60)))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void isDueFromTheExpiryOn() {
    Reservation reservation = reserved(BoatType.STANDARD);

    assertThat(reservation.isDue(reservation.expiresAt().minusSeconds(1))).isFalse();
    assertThat(reservation.isDue(reservation.expiresAt())).isTrue();
  }

  @Test
  void aNewReservationHasNoEndReasonOrFee() {
    Reservation reservation = reserved(BoatType.STANDARD);

    assertThat(reservation.endReason()).isNull();
    assertThat(reservation.holdFeeCents()).isNull();
  }
}
