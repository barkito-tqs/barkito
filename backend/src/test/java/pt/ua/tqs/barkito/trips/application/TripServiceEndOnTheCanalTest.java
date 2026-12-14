package pt.ua.tqs.barkito.trips.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationEventPublisher;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.application.DockService;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStateChanged;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.models.Position;
import pt.ua.tqs.barkito.payments.application.DepositService;
import pt.ua.tqs.barkito.rules.models.RulesOfUse;
import pt.ua.tqs.barkito.trips.models.Reservation;
import pt.ua.tqs.barkito.trips.models.Trip;
import pt.ua.tqs.barkito.trips.models.TripEndReason;
import pt.ua.tqs.barkito.trips.models.TripStatus;
import pt.ua.tqs.barkito.trips.port.BoatControl;
import pt.ua.tqs.barkito.trips.port.TripEndedNotice;
import pt.ua.tqs.barkito.trips.port.TripNotifier;
import pt.ua.tqs.barkito.trips.repository.ReservationRepository;
import pt.ua.tqs.barkito.trips.repository.TripRepository;

/** BR16: the trip of a boat that ends on the canal, without a berth and with no towing fee. */
@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
@Requirement("BRK-64")
class TripServiceEndOnTheCanalTest {

  private static final String CUSTOMER = "user-1";
  private static final Instant UNLOCKED = Instant.parse("2026-11-30T10:00:00Z");
  private static final Instant ENDED = Instant.parse("2026-11-30T10:12:20Z");
  private static final int PRICE_OF_12_MIN_20_S = 750;
  private static final int HOLD_FEE_OF_4_MIN_20_S = 125;
  private static final Position ON_THE_CANAL = new Position(40.6365, -8.6430);

  @Mock private TripRepository trips;
  @Mock private ReservationRepository reservations;
  @Mock private BoatService boats;
  @Mock private DockService docks;
  @Mock private BoatControl boatControl;
  @Mock private DepositService deposits;
  @Mock private TripNotifier notifier;
  @Mock private ApplicationEventPublisher events;

  private final Clock clock = Clock.fixed(ENDED, ZoneId.of("Europe/Lisbon"));
  private TripService service;
  private Boat boat;
  private Trip trip;

  @BeforeEach
  void aBoatOnTheCanal() {
    service =
        new TripService(
            trips, reservations, boats, docks, boatControl, deposits, notifier, clock, events);
    lenient().when(trips.saveAndFlush(any(Trip.class))).thenAnswer(call -> call.getArgument(0));
    theBoatReports(0, List.of());
  }

  private void theBoatReports(int battery, List<String> faults) {
    BoatStatus status = new BoatStatus(battery, null, ON_THE_CANAL, false, false, faults);
    boat =
        Boat.restore(
            UUID.randomUUID(),
            "T-01",
            BoatType.STANDARD,
            UUID.randomUUID(),
            BoatState.TOW_REQUIRED,
            status);
    trip =
        Trip.start(
            CUSTOMER,
            boat.id(),
            BoatType.STANDARD,
            UNLOCKED,
            RulesOfUse.DEFAULT.maxTripMinutes(),
            1);
    lenient()
        .when(trips.findLockedByBoatIdAndStatus(boat.id(), TripStatus.IN_PROGRESS))
        .thenReturn(Optional.of(trip));
  }

  @Test
  void aBoatThatRunsOutOfBatteryOnTheCanalEndsItsTrip() {
    service.onBoatStateChanged(new BoatStateChanged(boat, BoatState.IN_USE));

    assertThat(trip.status()).isEqualTo(TripStatus.ENDED);
    assertThat(trip.endBerthId()).isNull();
    assertThat(trip.endedAt()).isEqualTo(ENDED);
    verify(trips).saveAndFlush(trip);
    verifyNoInteractions(deposits);
    verifyNoInteractions(boatControl);
    verify(events)
        .publishEvent(
            new TripEndedOnTheCanal(
                CUSTOMER,
                new TripEndedNotice(
                    trip.id(), TripEndReason.BATTERY_EMPTY, PRICE_OF_12_MIN_20_S, 0)));
  }

  @Test
  void aFaultOnTheCanalEndsTheTripAsBoatFault() {
    theBoatReports(40, List.of("MOTOR_OVERHEAT"));

    service.onBoatStateChanged(new BoatStateChanged(boat, BoatState.IN_USE));

    assertThat(trip.status()).isEqualTo(TripStatus.ENDED);
    verifyNoInteractions(deposits);
    verify(events)
        .publishEvent(
            new TripEndedOnTheCanal(
                CUSTOMER,
                new TripEndedNotice(trip.id(), TripEndReason.BOAT_FAULT, PRICE_OF_12_MIN_20_S, 0)));
  }

  @Test
  void aReadingWithBothEndsTheTripAsBatteryEmpty() {
    theBoatReports(0, List.of("MOTOR_OVERHEAT"));

    service.onBoatStateChanged(new BoatStateChanged(boat, BoatState.IN_USE));

    verify(events)
        .publishEvent(
            new TripEndedOnTheCanal(
                CUSTOMER,
                new TripEndedNotice(
                    trip.id(), TripEndReason.BATTERY_EMPTY, PRICE_OF_12_MIN_20_S, 0)));
  }

  @Test
  void aTripFromAReservationEndedOnTheCanalAddsTheHoldFee() {
    Reservation reservation = Reservation.start(CUSTOMER, boat.id(), BoatType.STANDARD, UNLOCKED);
    reservation.convert(UNLOCKED.plusSeconds(260));
    Trip fromReservation =
        Trip.start(reservation, UNLOCKED, RulesOfUse.DEFAULT.maxTripMinutes(), 1);
    when(trips.findLockedByBoatIdAndStatus(boat.id(), TripStatus.IN_PROGRESS))
        .thenReturn(Optional.of(fromReservation));
    when(reservations.findById(reservation.id())).thenReturn(Optional.of(reservation));

    service.onBoatStateChanged(new BoatStateChanged(boat, BoatState.IN_USE));

    int withHoldFee = PRICE_OF_12_MIN_20_S + HOLD_FEE_OF_4_MIN_20_S;
    assertThat(fromReservation.priceCents()).isEqualTo(withHoldFee);
    verify(deposits, never()).settleAfterCommit(any(), anyInt());

    service.onTripEndedOnTheCanal(
        new TripEndedOnTheCanal(
            CUSTOMER,
            new TripEndedNotice(fromReservation.id(), TripEndReason.BATTERY_EMPTY, withHoldFee)));

    verify(deposits).settleAfterCommit(fromReservation.id(), withHoldFee);
  }

  /**
   * The failure order the review named: the trip ends and one more step of the reading fails, so
   * the whole transaction rolls back. Nothing may have been charged by then.
   */
  @Test
  void aFailureAfterTheTripEndsChargesNothing() {
    doThrow(new IllegalStateException("a later listener failed"))
        .when(events)
        .publishEvent(any(TripEndedOnTheCanal.class));

    assertThatThrownBy(
            () -> service.onBoatStateChanged(new BoatStateChanged(boat, BoatState.IN_USE)))
        .isInstanceOf(IllegalStateException.class);
    verifyNoInteractions(deposits);
  }

  @Test
  void thePriceIsSettledAfterTheCommit() {
    TripEndedNotice notice =
        new TripEndedNotice(trip.id(), TripEndReason.BATTERY_EMPTY, PRICE_OF_12_MIN_20_S);
    when(deposits.settleAfterCommit(trip.id(), PRICE_OF_12_MIN_20_S)).thenReturn(true);

    service.onTripEndedOnTheCanal(new TripEndedOnTheCanal(CUSTOMER, notice));

    InOrder order = inOrder(deposits, notifier);
    order.verify(deposits).settleAfterCommit(trip.id(), PRICE_OF_12_MIN_20_S);
    order.verify(notifier).tripEnded(CUSTOMER, notice);
  }

  @Test
  void aSettlementThatFailsAfterTheCommitDoesNotTellTheUserTheyPaid() {
    TripEndedNotice notice =
        new TripEndedNotice(trip.id(), TripEndReason.BATTERY_EMPTY, PRICE_OF_12_MIN_20_S);
    when(deposits.settleAfterCommit(trip.id(), PRICE_OF_12_MIN_20_S)).thenReturn(false);

    service.onTripEndedOnTheCanal(new TripEndedOnTheCanal(CUSTOMER, notice));

    verify(notifier, never()).tripEnded(any(), any());
  }

  @ParameterizedTest
  @MethodSource("otherStateChanges")
  void otherStateChangesEndNoTrip(BoatState previous, BoatState now) {
    Boat other =
        Boat.restore(UUID.randomUUID(), "T-01", BoatType.STANDARD, UUID.randomUUID(), now, null);

    service.onBoatStateChanged(new BoatStateChanged(other, previous));

    verify(trips, never()).findLockedByBoatIdAndStatus(any(), any());
    verifyNoInteractions(deposits);
  }

  static Stream<Arguments> otherStateChanges() {
    return Stream.of(
        Arguments.of(BoatState.RETURN_REQUIRED, BoatState.TOW_REQUIRED),
        Arguments.of(BoatState.IN_USE, BoatState.AVAILABLE),
        Arguments.of(BoatState.IN_USE, BoatState.REPAIR_REQUIRED),
        Arguments.of(BoatState.RESERVED, BoatState.REPAIR_REQUIRED));
  }

  @Test
  void withoutATripInProgressNothingIsEnded(CapturedOutput output) {
    when(trips.findLockedByBoatIdAndStatus(boat.id(), TripStatus.IN_PROGRESS))
        .thenReturn(Optional.empty());

    service.onBoatStateChanged(new BoatStateChanged(boat, BoatState.IN_USE));

    verifyNoInteractions(deposits);
    assertThat(output).contains("T-01");
  }

  @Test
  void theEndUserIsToldAfterTheCommit() {
    TripEndedNotice notice =
        new TripEndedNotice(trip.id(), TripEndReason.BATTERY_EMPTY, PRICE_OF_12_MIN_20_S);
    TripEndedOnTheCanal event = new TripEndedOnTheCanal(CUSTOMER, notice);
    when(deposits.settleAfterCommit(trip.id(), PRICE_OF_12_MIN_20_S)).thenReturn(true);

    service.onTripEndedOnTheCanal(event);

    verify(deposits).settleAfterCommit(trip.id(), PRICE_OF_12_MIN_20_S);
    verify(notifier).tripEnded(CUSTOMER, notice);
  }

  @Test
  void aSettlementThatFailsUnexpectedlyIsLoggedAndTheUserIsNotTold(CapturedOutput output) {
    TripEndedNotice notice =
        new TripEndedNotice(trip.id(), TripEndReason.BATTERY_EMPTY, PRICE_OF_12_MIN_20_S);
    when(deposits.settleAfterCommit(trip.id(), PRICE_OF_12_MIN_20_S))
        .thenThrow(new IllegalStateException("the database is down"));

    service.onTripEndedOnTheCanal(new TripEndedOnTheCanal(CUSTOMER, notice));

    assertThat(output).contains("ERROR").contains(trip.id().toString()).doesNotContain(CUSTOMER);
    verify(notifier, never()).tripEnded(any(), any());
  }

  @Test
  void aNoticeThatFailsIsLoggedNotThrown(CapturedOutput output) {
    TripEndedNotice notice =
        new TripEndedNotice(trip.id(), TripEndReason.BATTERY_EMPTY, PRICE_OF_12_MIN_20_S);
    TripEndedOnTheCanal event = new TripEndedOnTheCanal(CUSTOMER, notice);
    when(deposits.settleAfterCommit(trip.id(), PRICE_OF_12_MIN_20_S)).thenReturn(true);
    doThrow(new RuntimeException("broker down")).when(notifier).tripEnded(CUSTOMER, notice);

    service.onTripEndedOnTheCanal(event);

    assertThat(output).contains("ERROR").contains(trip.id().toString()).doesNotContain(CUSTOMER);
  }
}
