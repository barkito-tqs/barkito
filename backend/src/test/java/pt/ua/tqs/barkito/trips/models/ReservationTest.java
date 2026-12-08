package pt.ua.tqs.barkito.trips.models;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import pt.ua.tqs.barkito.fleet.models.BoatType;

@Requirement("BRK-51")
class ReservationTest {

  private static final Instant TEN_O_CLOCK = Instant.parse("2026-12-01T10:00:00Z");

  @Test
  @Requirement("BRK-50")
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
  @Requirement("BRK-50")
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

  private static Reservation reserved(BoatType type) {
    return Reservation.start("ana", UUID.randomUUID(), type, TEN_O_CLOCK);
  }

  @Test
  void cancellingChargesTheStartedMinutes() {
    Reservation reservation = reserved(BoatType.STANDARD);
    Instant now = TEN_O_CLOCK.plus(Duration.ofMinutes(4).plusSeconds(20));

    reservation.cancel(now);

    assertThat(reservation.status()).isEqualTo(ReservationStatus.CANCELLED);
    assertThat(reservation.endReason()).isEqualTo(ReservationEndReason.CANCELLED_BY_USER);
    assertThat(reservation.holdFeeCents()).isEqualTo(125);
    assertThat(reservation.endedAt()).isEqualTo(now);
  }

  @Test
  void cancellingAtTheExpiryExpiresInstead() {
    Reservation reservation = reserved(BoatType.STANDARD);

    reservation.cancel(reservation.expiresAt());

    assertThat(reservation.status()).isEqualTo(ReservationStatus.EXPIRED);
    assertThat(reservation.endReason()).isEqualTo(ReservationEndReason.EXPIRED);
    assertThat(reservation.holdFeeCents()).isEqualTo(375);
    assertThat(reservation.endedAt()).isEqualTo(reservation.expiresAt());
  }

  @Test
  void expiringChargesTheMaximumAndEndsAtTheExpiry() {
    Reservation reservation = reserved(BoatType.XL);

    reservation.expire();

    assertThat(reservation.status()).isEqualTo(ReservationStatus.EXPIRED);
    assertThat(reservation.holdFeeCents()).isEqualTo(750);
    assertThat(reservation.endedAt()).isEqualTo(reservation.expiresAt());
  }

  @Test
  void aFaultCancelsWithNoFee() {
    Reservation reservation = reserved(BoatType.XL);
    Instant now = TEN_O_CLOCK.plus(Duration.ofMinutes(7));

    reservation.cancelForFault(now);

    assertThat(reservation.status()).isEqualTo(ReservationStatus.CANCELLED);
    assertThat(reservation.endReason()).isEqualTo(ReservationEndReason.BOAT_FAULT);
    assertThat(reservation.holdFeeCents()).isEqualTo(Reservation.NO_FEE);
    assertThat(reservation.endedAt()).isEqualTo(now);
  }

  @Test
  @Requirement("BRK-52")
  void convertingIntoATripKeepsTheStartedMinutesAsTheHoldFee() {
    Reservation reservation = reserved(BoatType.STANDARD);
    Instant now = TEN_O_CLOCK.plus(Duration.ofMinutes(4).plusSeconds(20));

    reservation.convert(now);

    assertThat(reservation.status()).isEqualTo(ReservationStatus.CONVERTED);
    assertThat(reservation.endReason()).isNull();
    assertThat(reservation.holdFeeCents()).isEqualTo(125);
    assertThat(reservation.endedAt()).isEqualTo(now);
  }

  @Test
  @Requirement("BRK-52")
  void convertingAt1459StillWorks() {
    Reservation reservation = reserved(BoatType.STANDARD);

    reservation.convert(reservation.expiresAt().minusSeconds(1));

    assertThat(reservation.status()).isEqualTo(ReservationStatus.CONVERTED);
    assertThat(reservation.holdFeeCents()).isEqualTo(375);
  }

  @Test
  @Requirement("BRK-52")
  void convertingAtTheExpiryExpiresAndIsRefused() {
    Reservation reservation = reserved(BoatType.STANDARD);
    Instant expiry = reservation.expiresAt();

    assertThatThrownBy(() -> reservation.convert(expiry))
        .isInstanceOf(ReservationExpiredException.class);
    assertThat(reservation.status()).isEqualTo(ReservationStatus.EXPIRED);
    assertThat(reservation.holdFeeCents()).isEqualTo(375);
  }

  @Test
  void anEndedReservationCannotEndAgain() {
    Reservation reservation = reserved(BoatType.STANDARD);
    reservation.cancel(TEN_O_CLOCK.plusSeconds(30));
    Instant later = TEN_O_CLOCK.plusSeconds(60);

    assertThatThrownBy(() -> reservation.cancel(later)).isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(reservation::expire).isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> reservation.cancelForFault(later))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> reservation.convert(later)).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void isDueFromTheExpiryOn() {
    Reservation reservation = reserved(BoatType.STANDARD);

    assertThat(reservation.isDue(reservation.expiresAt().minusSeconds(1))).isFalse();
    assertThat(reservation.isDue(reservation.expiresAt())).isTrue();
  }

  @Test
  @Requirement("BRK-50")
  void aNewReservationHasNoEndReasonOrFee() {
    Reservation reservation = reserved(BoatType.STANDARD);

    assertThat(reservation.endReason()).isNull();
    assertThat(reservation.holdFeeCents()).isNull();
  }
}
