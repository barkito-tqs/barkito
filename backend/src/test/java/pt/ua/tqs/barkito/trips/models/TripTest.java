package pt.ua.tqs.barkito.trips.models;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.models.Position;

@Requirement("BRK-53")
class TripTest {

  private static final Instant UNLOCKED = Instant.parse("2026-11-30T10:00:00Z");
  private static final UUID BERTH = UUID.randomUUID();
  private static final int MAX_MINUTES = 90;

  private static Instant after(int minutes, int seconds) {
    return UNLOCKED.plus(Duration.ofMinutes(minutes).plusSeconds(seconds));
  }

  private static Trip aTrip() {
    return Trip.start("user-1", UUID.randomUUID(), BoatType.STANDARD, UNLOCKED, MAX_MINUTES, 1);
  }

  @Test
  @Requirement("BRK-71")
  void aTripKeepsTheDockItStartedFrom() {
    UUID dock = UUID.randomUUID();

    Trip trip =
        Trip.start("user-1", UUID.randomUUID(), BoatType.STANDARD, UNLOCKED, MAX_MINUTES, 1, dock);

    assertThat(trip.startDockId()).contains(dock);
  }

  @Test
  @Requirement("BRK-71")
  void aTripMayStartFromAnUnknownDock() {
    Trip trip =
        Trip.start("user-1", UUID.randomUUID(), BoatType.STANDARD, UNLOCKED, MAX_MINUTES, 1, null);

    assertThat(trip.startDockId()).isEmpty();
  }

  @Test
  @Requirement("BRK-52")
  void aTripKeepsHowManyPeopleAreOnBoard() {
    Trip trip =
        Trip.start("user-1", UUID.randomUUID(), BoatType.STANDARD, UNLOCKED, MAX_MINUTES, 3);

    assertThat(trip.passengers()).isEqualTo(3);
  }

  @Test
  @Requirement("BRK-52")
  void aTripCarriesAtLeastItsDriver() {
    assertThatThrownBy(
            () ->
                Trip.start(
                    "user-1", UUID.randomUUID(), BoatType.STANDARD, UNLOCKED, MAX_MINUTES, 0))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  @Requirement("BRK-52")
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
  @Requirement("BRK-56")
  void endingATripStoresItsPriceBreakdown() {
    Trip trip = aTrip();

    trip.end(BERTH, UNLOCKED.plus(Duration.ofMinutes(95)), TripPrice.NO_HOLD_FEE);

    assertThat(trip.price()).contains(new TripPrice(100, 90, 4500, 5, 375, 0, 0));
    assertThat(trip.priceCents()).isEqualTo(4975);
  }

  @Test
  @Requirement("BRK-65")
  void aNewTripKeepsItsMaximum() {
    Trip trip = Trip.start("user-1", UUID.randomUUID(), BoatType.STANDARD, UNLOCKED, 60, 1);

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
  @Requirement("BRK-56")
  void aTripFromAReservationAddsItsHoldFeeToThePrice() {
    Reservation reservation =
        Reservation.start("user-1", UUID.randomUUID(), BoatType.STANDARD, UNLOCKED);
    Instant unlocked = UNLOCKED.plus(Duration.ofMinutes(4).plusSeconds(20));
    reservation.convert(unlocked);
    Trip trip = Trip.start(reservation, unlocked, MAX_MINUTES, 1);

    trip.end(
        BERTH, unlocked.plus(Duration.ofMinutes(12).plusSeconds(20)), reservation.holdFeeCents());

    assertThat(trip.reservationId()).contains(reservation.id());
    assertThat(trip.priceCents()).isEqualTo(875);
  }

  @Test
  @Requirement("BRK-52")
  void onlyAConvertedReservationStartsATrip() {
    Reservation active =
        Reservation.start("user-1", UUID.randomUUID(), BoatType.STANDARD, UNLOCKED);

    assertThatThrownBy(() -> Trip.start(active, UNLOCKED, MAX_MINUTES, 1))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  @Requirement("BRK-65")
  void noWarningBeforeTenMinutesToTheMaximum() {
    assertThat(aTrip().dueWarning(after(79, 59))).isEmpty();
  }

  @Test
  @Requirement("BRK-65")
  void warnedTenMinutesBeforeTheMaximum() {
    Trip trip = aTrip();

    assertThat(trip.dueWarning(after(80, 0))).contains(OvertimeWarning.APPROACHING);
    trip.warn(OvertimeWarning.APPROACHING, after(80, 0));
    assertThat(trip.dueWarning(after(85, 0))).isEmpty();
  }

  @Test
  @Requirement("BRK-65")
  void warnedAtTheMaximum() {
    Trip trip = aTrip();
    trip.warn(OvertimeWarning.APPROACHING, after(80, 0));

    assertThat(trip.dueWarning(after(90, 0))).contains(OvertimeWarning.LIMIT_REACHED);
    trip.warn(OvertimeWarning.LIMIT_REACHED, after(90, 0));
    assertThat(trip.dueWarning(after(100, 0))).isEmpty();
  }

  @Test
  @Requirement("BRK-65")
  void aLateCheckSendsOnlyTheLimitWarning() {
    Trip trip = aTrip();

    assertThat(trip.dueWarning(after(95, 0))).contains(OvertimeWarning.LIMIT_REACHED);
    trip.warn(OvertimeWarning.LIMIT_REACHED, after(95, 0));
    assertThat(trip.dueWarning(after(95, 0))).isEmpty();
  }

  @Test
  @Requirement("BRK-65")
  void anEndedTripIsNotWarned() {
    Trip trip = aTrip();
    trip.end(BERTH, after(85, 0), TripPrice.NO_HOLD_FEE);

    assertThat(trip.dueWarning(after(85, 0))).isEmpty();
  }

  @Test
  @Requirement("BRK-49")
  void at21NothingIsOwed() {
    assertThat(aTrip().dueBatteryAlerts(21, false)).isEmpty();
  }

  @Test
  @Requirement("BRK-49")
  void at20TheUserIsOwedAWarning() {
    assertThat(aTrip().dueBatteryAlerts(20, false)).containsExactly(BatteryAlert.USER);
  }

  @Test
  @Requirement("BRK-49")
  void at11TheOperatorIsNotOwed() {
    Trip trip = aTrip();
    trip.markBatteryAlerts(Set.of(BatteryAlert.USER), UNLOCKED);

    assertThat(trip.dueBatteryAlerts(11, false)).isEmpty();
  }

  @Test
  @Requirement("BRK-49")
  void at10TheOperatorIsOwedAnAlert() {
    Trip trip = aTrip();
    trip.markBatteryAlerts(Set.of(BatteryAlert.USER), UNLOCKED);

    assertThat(trip.dueBatteryAlerts(10, false)).containsExactly(BatteryAlert.OPERATOR);
  }

  @Test
  @Requirement("BRK-49")
  void aDropPastBothLimitsOwesBoth() {
    assertThat(aTrip().dueBatteryAlerts(9, false))
        .containsExactlyInAnyOrder(BatteryAlert.USER, BatteryAlert.OPERATOR);
  }

  @Test
  @Requirement("BRK-49")
  void eachAlertIsOwedOncePerTrip() {
    Trip trip = aTrip();
    trip.markBatteryAlerts(trip.dueBatteryAlerts(9, false), UNLOCKED);

    assertThat(trip.dueBatteryAlerts(8, false)).isEmpty();
  }

  @Test
  @Requirement("BRK-49")
  void withNoFreeBerthTheOperatorIsOwedAt20() {
    assertThat(aTrip().dueBatteryAlerts(20, true))
        .containsExactlyInAnyOrder(BatteryAlert.USER, BatteryAlert.OPERATOR);
  }

  @Test
  @Requirement("BRK-49")
  void withNoFreeBerthNothingIsOwedAt21() {
    assertThat(aTrip().dueBatteryAlerts(21, true)).isEmpty();
  }

  @Test
  @Requirement("BRK-49")
  void anEndedTripOwesNothing() {
    Trip trip = aTrip();
    trip.end(BERTH, after(12, 0), TripPrice.NO_HOLD_FEE);

    assertThat(trip.dueBatteryAlerts(5, true)).isEmpty();
  }

  @Test
  @Requirement("BRK-64")
  void aTripEndedOnTheCanalIsChargedUntilThenWithoutABerth() {
    Trip trip = aTrip();
    Instant ended = UNLOCKED.plus(Duration.ofMinutes(12).plusSeconds(20));

    trip.endOnTheCanal(ended, TripPrice.NO_HOLD_FEE);

    assertThat(trip.status()).isEqualTo(TripStatus.ENDED);
    assertThat(trip.endedAt()).isEqualTo(ended);
    assertThat(trip.endBerthId()).isNull();
    assertThat(trip.priceCents()).isEqualTo(750);
    assertThat(trip.price().get().normalMinutes()).isEqualTo(13);
  }

  @Test
  @Requirement("BRK-64")
  void aTripEndedOnTheCanalKeepsTheHoldFeeOfItsReservation() {
    Reservation reservation =
        Reservation.start("user-1", UUID.randomUUID(), BoatType.STANDARD, UNLOCKED);
    Instant unlocked = UNLOCKED.plus(Duration.ofMinutes(4).plusSeconds(20));
    reservation.convert(unlocked);
    Trip trip = Trip.start(reservation, unlocked, MAX_MINUTES, 1);

    trip.endOnTheCanal(
        unlocked.plus(Duration.ofMinutes(12).plusSeconds(20)), reservation.holdFeeCents());

    assertThat(trip.priceCents()).isEqualTo(875);
  }

  @Test
  @Requirement("BRK-64")
  void anEndedTripIsNotEndedOnTheCanalAgain() {
    Trip trip = aTrip();
    trip.endOnTheCanal(UNLOCKED.plusSeconds(60), TripPrice.NO_HOLD_FEE);

    assertThatThrownBy(() -> trip.endOnTheCanal(UNLOCKED.plusSeconds(120), TripPrice.NO_HOLD_FEE))
        .isInstanceOf(IllegalStateException.class);
  }

  private static final Position ANCHOR = new Position(40.640000, -8.650000);

  /** One degree of latitude is about 111.2 km on the mean Earth sphere (PositionTest). */
  private static final double ONE_DEGREE_OF_LATITUDE_METRES = 111_195;

  private static Position metresNorthOf(Position anchor, int metres) {
    return new Position(
        anchor.latitude() + (double) metres / ONE_DEGREE_OF_LATITUDE_METRES, anchor.longitude());
  }

  @Test
  @Requirement("BRK-63")
  void firstReadingAnchorsTheStop() {
    Trip trip = aTrip();

    trip.trackPosition(ANCHOR, after(0, 5));

    assertThat(trip.stationarySince()).contains(after(0, 5));
  }

  @Test
  @Requirement("BRK-63")
  void within10MetresKeepsTheStop() {
    Trip trip = aTrip();
    trip.trackPosition(ANCHOR, after(0, 5));

    trip.trackPosition(metresNorthOf(ANCHOR, 9), after(3, 0));

    assertThat(trip.stationarySince()).contains(after(0, 5));
  }

  @Test
  @Requirement("BRK-63")
  void beyond10MetresRestartsTheStopAndTheWarning() {
    Trip trip = aTrip();
    trip.trackPosition(ANCHOR, after(0, 5));
    trip.warnAbandonment(after(5, 5));

    trip.trackPosition(metresNorthOf(ANCHOR, 11), after(6, 0));

    assertThat(trip.stationarySince()).contains(after(6, 0));
    assertThat(trip.dueAbandonment(after(11, 0))).contains(Abandonment.WARNING);
  }

  @Test
  @Requirement("BRK-63")
  void nullPositionChangesNothing() {
    Trip trip = aTrip();
    trip.trackPosition(ANCHOR, after(0, 5));

    trip.trackPosition(null, after(3, 0));

    assertThat(trip.stationarySince()).contains(after(0, 5));
  }

  @Test
  @Requirement("BRK-63")
  void dueAbandonmentBoundaries() {
    Trip trip = aTrip();
    trip.trackPosition(ANCHOR, after(0, 0));

    assertThat(trip.dueAbandonment(after(4, 59))).isEmpty();
    assertThat(trip.dueAbandonment(after(5, 0))).contains(Abandonment.WARNING);
    trip.warnAbandonment(after(5, 0));
    assertThat(trip.dueAbandonment(after(9, 59))).isEmpty();
    assertThat(trip.dueAbandonment(after(10, 0))).contains(Abandonment.END);
  }

  @Test
  @Requirement("BRK-63")
  void endIsDueEvenWhenNeverWarned() {
    Trip trip = aTrip();
    trip.trackPosition(ANCHOR, after(0, 0));

    assertThat(trip.dueAbandonment(after(10, 0))).contains(Abandonment.END);
  }

  @Test
  @Requirement("BRK-63")
  void endAbandonedChargesUntilTheStop() {
    Trip trip = aTrip();
    trip.trackPosition(ANCHOR, after(20, 0));

    trip.endAbandoned(null, TripPrice.NO_HOLD_FEE, 2000);

    assertThat(trip.status()).isEqualTo(TripStatus.ENDED);
    assertThat(trip.endedAt()).isEqualTo(after(20, 0));
    assertThat(trip.endBerthId()).isNull();
    assertThat(trip.priceCents()).isEqualTo(3100);
    assertThat(trip.price().get().recoveryFeeCents()).isEqualTo(2000);
  }

  @Test
  @Requirement("BRK-63")
  void endAbandonedRefusedWhenEndedOrNeverStopped() {
    Trip neverStopped = aTrip();

    assertThatThrownBy(() -> neverStopped.endAbandoned(null, TripPrice.NO_HOLD_FEE, 2000))
        .isInstanceOf(IllegalStateException.class);

    Trip ended = aTrip();
    ended.trackPosition(ANCHOR, after(5, 0));
    ended.end(BERTH, after(12, 0), TripPrice.NO_HOLD_FEE);

    assertThatThrownBy(() -> ended.endAbandoned(null, TripPrice.NO_HOLD_FEE, 2000))
        .isInstanceOf(IllegalStateException.class);
  }
}
