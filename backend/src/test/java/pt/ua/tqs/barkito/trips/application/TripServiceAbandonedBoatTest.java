package pt.ua.tqs.barkito.trips.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.PlatformTransactionManager;
import pt.ua.tqs.barkito.bdd.TestClock;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.application.DockService;
import pt.ua.tqs.barkito.fleet.models.Berth;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatStatusRecorded;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.models.Position;
import pt.ua.tqs.barkito.payments.application.DepositService;
import pt.ua.tqs.barkito.payments.models.PaymentGatewayException;
import pt.ua.tqs.barkito.rules.models.RulesOfUse;
import pt.ua.tqs.barkito.trips.models.Trip;
import pt.ua.tqs.barkito.trips.models.TripEndReason;
import pt.ua.tqs.barkito.trips.models.TripPrice;
import pt.ua.tqs.barkito.trips.models.TripStatus;
import pt.ua.tqs.barkito.trips.port.AbandonWarningNotice;
import pt.ua.tqs.barkito.trips.port.BoatControl;
import pt.ua.tqs.barkito.trips.port.TripEndedNotice;
import pt.ua.tqs.barkito.trips.port.TripNotifier;
import pt.ua.tqs.barkito.trips.repository.ReservationRepository;
import pt.ua.tqs.barkito.trips.repository.TripRepository;

/** BR15: warning the end user whose boat has been stationary for 5 minutes. */
@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
@Requirement("BRK-63")
class TripServiceAbandonedBoatTest {

  private static final String CUSTOMER = "user-1";
  private static final Instant UNLOCKED = Instant.parse("2026-12-14T10:00:00Z");
  private static final Position ANCHOR = new Position(40.640000, -8.650000);

  /** Where the boat stopped after moving on from {@link #ANCHOR}, more than 10 m away. */
  private static final Position STOP = new Position(40.650000, -8.650000);

  @Mock private TripRepository trips;
  @Mock private ReservationRepository reservations;
  @Mock private BoatService boats;
  @Mock private DockService docks;
  @Mock private BoatControl boatControl;
  @Mock private DepositService deposits;
  @Mock private TripNotifier notifier;
  @Mock private ApplicationEventPublisher events;
  @Mock private PlatformTransactionManager transactionManager;

  private final TestClock clock = new TestClock(ZoneId.of("Europe/Lisbon"));
  private TripService service;
  private StationaryBoatTracker tracker;
  private Trip trip;
  private UUID boatId;

  @BeforeEach
  void aTripStationarySinceTenOClock() {
    service =
        new TripService(
            trips, reservations, boats, docks, boatControl, deposits, notifier, clock, events);
    tracker = new StationaryBoatTracker(trips, clock, transactionManager);
    boatId = UUID.randomUUID();
    trip =
        Trip.start(
            CUSTOMER, boatId, BoatType.STANDARD, UNLOCKED, RulesOfUse.DEFAULT.maxTripMinutes(), 1);
    trip.trackPosition(ANCHOR, UNLOCKED);
    lenient().when(trips.findLockedById(trip.id())).thenReturn(Optional.of(trip));
    lenient()
        .when(trips.findLockedByBoatIdAndStatus(boatId, TripStatus.IN_PROGRESS))
        .thenReturn(Optional.of(trip));
    lenient().when(trips.saveAndFlush(any(Trip.class))).thenAnswer(call -> call.getArgument(0));
  }

  /** The telemetry reading of the boat at {@code position}, tracked as the tracker does. */
  private void aReading(Position position) {
    BoatStatus status = new BoatStatus(80, null, position, false, false, List.of());
    Boat boat =
        Boat.restore(
            boatId, "BK-001", BoatType.STANDARD, UUID.randomUUID(), BoatState.IN_USE, status);
    tracker.onBoatStatusRecorded(new BoatStatusRecorded(boat));
  }

  /** Moves the trip's anchor so the boat stopped at {@code when}, more than 10 m from the first. */
  private void stoppedSince(Instant when) {
    trip.trackPosition(STOP, when);
  }

  /** The boat reports its latest reading, outside a dock (BR15 ending on the canal). */
  private Boat theBoatOnTheCanal(BoatType type) {
    BoatStatus status = new BoatStatus(80, null, STOP, false, false, List.of());
    Boat boat = Boat.restore(boatId, "BK-001", type, UUID.randomUUID(), BoatState.IN_USE, status);
    lenient().when(boats.findById(boatId)).thenReturn(Optional.of(boat));
    return boat;
  }

  /** The boat reports its latest reading at {@code dockId}, where it stays until abandoned. */
  private Boat theBoatAtTheDock(UUID dockId) {
    BoatStatus status = new BoatStatus(80, dockId, STOP, false, false, List.of());
    Boat boat =
        Boat.restore(
            boatId, "BK-001", BoatType.STANDARD, UUID.randomUUID(), BoatState.IN_USE, status);
    lenient().when(boats.findById(boatId)).thenReturn(Optional.of(boat));
    return boat;
  }

  @Test
  void warnsOnceAtFiveMinutes() {
    ArgumentCaptor<AbandonWarningNotice> capture =
        ArgumentCaptor.forClass(AbandonWarningNotice.class);
    clock.set(UNLOCKED.plus(Duration.ofMinutes(5)));

    service.checkAbandoned(trip.id());
    clock.set(UNLOCKED.plus(Duration.ofMinutes(5)).plusSeconds(10));
    service.checkAbandoned(trip.id());

    verify(notifier).abandonWarning(eq(CUSTOMER), capture.capture());
    AbandonWarningNotice notice = capture.getValue();
    assertThat(notice.type()).isEqualTo(AbandonWarningNotice.NOTICE_TYPE);
    assertThat(notice.tripId()).isEqualTo(trip.id());
    assertThat(notice.stationarySince()).isEqualTo(UNLOCKED);
    assertThat(notice.recoveryFeeCents()).isEqualTo(2000);
  }

  @Test
  void movedAfterWarningIsNotEnded() {
    clock.set(UNLOCKED.plus(Duration.ofMinutes(5)));
    service.checkAbandoned(trip.id());

    // The boat moves more than 10 m at 10:09, so the tracker re-anchors the stop at 10:09.
    clock.set(UNLOCKED.plus(Duration.ofMinutes(9)));
    aReading(new Position(40.650000, -8.650000));

    // The stop moved to 10:09, so at 10:10 the trip owes neither an end nor another warning.
    assertThat(trip.stationarySince()).contains(UNLOCKED.plus(Duration.ofMinutes(9)));
    assertThat(trip.dueAbandonment(UNLOCKED.plus(Duration.ofMinutes(10)))).isEmpty();

    clock.set(UNLOCKED.plus(Duration.ofMinutes(10)));
    service.checkAbandoned(trip.id());

    assertThat(trip.status()).isEqualTo(TripStatus.IN_PROGRESS);
    verify(notifier, times(1)).abandonWarning(eq(CUSTOMER), any(AbandonWarningNotice.class));
  }

  /**
   * The reading that moved the boat has committed but the tracker has not run yet when the check
   * locks the trip: the check sees the move itself, so the trip neither ends nor pays a fee.
   */
  @Test
  void aMoveCommittedBeforeTheTrackerRanIsNotEnded() {
    theBoatOnTheCanal(BoatType.STANDARD);
    Instant check = UNLOCKED.plus(Duration.ofMinutes(10));
    clock.set(check);

    service.checkAbandoned(trip.id());

    assertThat(trip.status()).isEqualTo(TripStatus.IN_PROGRESS);
    assertThat(trip.stationarySince()).contains(check);
    verify(boats, never()).abandon(any());
    verifyNoInteractions(deposits, boatControl, events, notifier);
  }

  /**
   * The notice is sent inside the transaction, after the flush, so a notifier failure propagates
   * and the mark is rolled back (BR12 does the same for overtime).
   */
  @Test
  void notifierFailureRollsBackTheMark() {
    clock.set(UNLOCKED.plus(Duration.ofMinutes(5)));
    doThrow(new IllegalStateException("broker down"))
        .when(notifier)
        .abandonWarning(eq(CUSTOMER), any(AbandonWarningNotice.class));

    assertThatThrownBy(() -> service.checkAbandoned(trip.id()))
        .isInstanceOf(IllegalStateException.class);

    InOrder order = inOrder(trips, notifier);
    order.verify(trips).saveAndFlush(trip);
    order.verify(notifier).abandonWarning(eq(CUSTOMER), any(AbandonWarningNotice.class));
  }

  @Test
  void endsOnTheCanalWithRecoveryFee() {
    Instant stoppedAt = UNLOCKED.plus(Duration.ofMinutes(20));
    stoppedSince(stoppedAt);
    Boat boat = theBoatOnTheCanal(BoatType.STANDARD);
    when(boats.abandon(boatId)).thenReturn(boat);
    clock.set(UNLOCKED.plus(Duration.ofMinutes(30)));

    service.checkAbandoned(trip.id());

    assertThat(trip.status()).isEqualTo(TripStatus.ENDED);
    assertThat(trip.endedAt()).isEqualTo(stoppedAt);
    assertThat(trip.priceCents()).isEqualTo(3100);
    verify(boats).abandon(boatId);
    verify(deposits).settle(trip.id(), 3100);
    verifyNoInteractions(boatControl);
    verify(events)
        .publishEvent(
            new AbandonedTripEnded(
                CUSTOMER, new TripEndedNotice(trip.id(), TripEndReason.ABANDONED, 3100, 2000)));
  }

  @Test
  void endsOnTheCanalXl() {
    Instant stoppedAt = UNLOCKED.plus(Duration.ofMinutes(5));
    UUID xlBoatId = UUID.randomUUID();
    Trip xl =
        Trip.start(
            CUSTOMER, xlBoatId, BoatType.XL, UNLOCKED, RulesOfUse.DEFAULT.maxTripMinutes(), 1);
    xl.trackPosition(ANCHOR, UNLOCKED);
    xl.trackPosition(STOP, stoppedAt);
    BoatStatus status = new BoatStatus(80, null, STOP, false, false, List.of());
    Boat xlBoat =
        Boat.restore(xlBoatId, "BK-002", BoatType.XL, UUID.randomUUID(), BoatState.IN_USE, status);
    when(trips.findLockedById(xl.id())).thenReturn(Optional.of(xl));
    when(boats.findById(xlBoatId)).thenReturn(Optional.of(xlBoat));
    when(boats.abandon(xlBoatId)).thenReturn(xlBoat);
    clock.set(UNLOCKED.plus(Duration.ofMinutes(30)));

    service.checkAbandoned(xl.id());

    assertThat(xl.status()).isEqualTo(TripStatus.ENDED);
    assertThat(xl.priceCents()).isEqualTo(4700);
    verify(boats).abandon(xlBoatId);
    verify(deposits).settle(xl.id(), 4700);
    verifyNoInteractions(boatControl);
    verify(events)
        .publishEvent(
            new AbandonedTripEnded(
                CUSTOMER, new TripEndedNotice(xl.id(), TripEndReason.ABANDONED, 4700, 4000)));
  }

  @Test
  void endsAtTheDockInTheLowestFreeBerthWithoutFee() {
    Instant stoppedAt = UNLOCKED.plus(Duration.ofMinutes(12)).plusSeconds(20);
    stoppedSince(stoppedAt);
    UUID dockId = UUID.randomUUID();
    Berth berth2 = new Berth(UUID.randomUUID(), dockId, 2, true);
    Berth berth5 = new Berth(UUID.randomUUID(), dockId, 5, true);
    Boat boat = theBoatAtTheDock(dockId);
    when(docks.freeBerthsAt(dockId)).thenReturn(List.of(berth5, berth2));
    when(docks.lockBerth(berth2.id())).thenReturn(Optional.of(berth2));
    when(boats.isBerthTakenByAnotherBoat(berth2.id(), boatId)).thenReturn(false);
    lenient().when(docks.lockBerth(berth5.id())).thenReturn(Optional.of(berth5));
    lenient().when(boats.isBerthTakenByAnotherBoat(berth5.id(), boatId)).thenReturn(false);
    lenient().when(boats.endTrip(boatId, berth2.id(), false)).thenReturn(boat);
    clock.set(UNLOCKED.plus(Duration.ofMinutes(30)));

    service.checkAbandoned(trip.id());

    assertThat(trip.status()).isEqualTo(TripStatus.ENDED);
    assertThat(trip.endedAt()).isEqualTo(stoppedAt);
    assertThat(trip.endBerthId()).isEqualTo(berth2.id());
    assertThat(trip.priceCents()).isEqualTo(750);
    InOrder order = inOrder(docks, boats);
    order.verify(docks).lockBerth(berth2.id());
    order.verify(boats).isBerthTakenByAnotherBoat(berth2.id(), boatId);
    order.verify(boats).endTrip(boatId, berth2.id(), false);
    verify(boatControl).lock("BK-001");
    verify(deposits).settle(trip.id(), 750);
    verify(events)
        .publishEvent(
            new AbandonedTripEnded(
                CUSTOMER, new TripEndedNotice(trip.id(), TripEndReason.ABANDONED, 750, 0)));
  }

  @Test
  void aFreeBerthThatIsOutOfServiceOnceLockedIsSkipped() {
    Instant stoppedAt = UNLOCKED.plus(Duration.ofMinutes(12)).plusSeconds(20);
    stoppedSince(stoppedAt);
    UUID dockId = UUID.randomUUID();
    Berth berth2 = new Berth(UUID.randomUUID(), dockId, 2, false);
    Berth berth5 = new Berth(UUID.randomUUID(), dockId, 5, true);
    Boat boat = theBoatAtTheDock(dockId);
    when(docks.freeBerthsAt(dockId)).thenReturn(List.of(berth2, berth5));
    when(docks.lockBerth(berth2.id())).thenReturn(Optional.of(berth2));
    when(docks.lockBerth(berth5.id())).thenReturn(Optional.of(berth5));
    when(boats.isBerthTakenByAnotherBoat(berth5.id(), boatId)).thenReturn(false);
    when(boats.endTrip(boatId, berth5.id(), false)).thenReturn(boat);
    clock.set(UNLOCKED.plus(Duration.ofMinutes(30)));

    service.checkAbandoned(trip.id());

    assertThat(trip.status()).isEqualTo(TripStatus.ENDED);
    assertThat(trip.endBerthId()).isEqualTo(berth5.id());
    assertThat(trip.priceCents()).isEqualTo(750);
    verify(boats).endTrip(boatId, berth5.id(), false);
    verify(boats, never()).endTrip(boatId, berth2.id(), false);
    verify(boatControl).lock("BK-001");
    verify(deposits).settle(trip.id(), 750);
  }

  @Test
  void aFreeBerthOfAnotherDockOnceLockedIsSkipped() {
    Instant stoppedAt = UNLOCKED.plus(Duration.ofMinutes(12)).plusSeconds(20);
    stoppedSince(stoppedAt);
    UUID dockId = UUID.randomUUID();
    Berth berth3 = new Berth(UUID.randomUUID(), UUID.randomUUID(), 3, true);
    Berth berth7 = new Berth(UUID.randomUUID(), dockId, 7, true);
    Boat boat = theBoatAtTheDock(dockId);
    when(docks.freeBerthsAt(dockId)).thenReturn(List.of(berth3, berth7));
    when(docks.lockBerth(berth3.id())).thenReturn(Optional.of(berth3));
    when(docks.lockBerth(berth7.id())).thenReturn(Optional.of(berth7));
    when(boats.isBerthTakenByAnotherBoat(berth7.id(), boatId)).thenReturn(false);
    when(boats.endTrip(boatId, berth7.id(), false)).thenReturn(boat);
    clock.set(UNLOCKED.plus(Duration.ofMinutes(30)));

    service.checkAbandoned(trip.id());

    assertThat(trip.status()).isEqualTo(TripStatus.ENDED);
    assertThat(trip.endBerthId()).isEqualTo(berth7.id());
    assertThat(trip.priceCents()).isEqualTo(750);
    verify(boats).endTrip(boatId, berth7.id(), false);
    verify(boats, never()).endTrip(boatId, berth3.id(), false);
    verify(boatControl).lock("BK-001");
    verify(deposits).settle(trip.id(), 750);
  }

  @Test
  void anOutOfServiceBerthWithNoOtherFreeBerthReturnsTheBoatRequiredWithoutFee() {
    Instant stoppedAt = UNLOCKED.plus(Duration.ofMinutes(12)).plusSeconds(20);
    stoppedSince(stoppedAt);
    UUID dockId = UUID.randomUUID();
    Berth berth4 = new Berth(UUID.randomUUID(), dockId, 4, false);
    Boat boat = theBoatAtTheDock(dockId);
    when(docks.freeBerthsAt(dockId)).thenReturn(List.of(berth4));
    when(docks.lockBerth(berth4.id())).thenReturn(Optional.of(berth4));
    when(boats.abandon(boatId)).thenReturn(boat);
    clock.set(UNLOCKED.plus(Duration.ofMinutes(30)));

    service.checkAbandoned(trip.id());

    assertThat(trip.status()).isEqualTo(TripStatus.ENDED);
    assertThat(trip.endBerthId()).isNull();
    assertThat(trip.priceCents()).isEqualTo(750);
    verify(boats).abandon(boatId);
    verify(boats, never()).endTrip(any(), any(), anyBoolean());
    verify(boatControl).lock("BK-001");
    verify(deposits).settle(trip.id(), 750);
  }

  @Test
  void dockWithAllBerthsTakenGoesToReturnRequiredWithoutFee() {
    Instant stoppedAt = UNLOCKED.plus(Duration.ofMinutes(12)).plusSeconds(20);
    stoppedSince(stoppedAt);
    UUID dockId = UUID.randomUUID();
    Berth berth3 = new Berth(UUID.randomUUID(), dockId, 3, true);
    Boat boat = theBoatAtTheDock(dockId);
    when(docks.freeBerthsAt(dockId)).thenReturn(List.of(berth3));
    when(docks.lockBerth(berth3.id())).thenReturn(Optional.of(berth3));
    when(boats.isBerthTakenByAnotherBoat(berth3.id(), boatId)).thenReturn(true);
    when(boats.abandon(boatId)).thenReturn(boat);
    clock.set(UNLOCKED.plus(Duration.ofMinutes(30)));

    service.checkAbandoned(trip.id());

    assertThat(trip.status()).isEqualTo(TripStatus.ENDED);
    assertThat(trip.endedAt()).isEqualTo(stoppedAt);
    assertThat(trip.endBerthId()).isNull();
    assertThat(trip.priceCents()).isEqualTo(750);
    verify(boats).abandon(boatId);
    verify(boats, never()).endTrip(any(), any(), anyBoolean());
    verify(boatControl).lock("BK-001");
    verify(deposits).settle(trip.id(), 750);
    verify(events)
        .publishEvent(
            new AbandonedTripEnded(
                CUSTOMER, new TripEndedNotice(trip.id(), TripEndReason.ABANDONED, 750, 0)));
  }

  @Test
  void gatewayFailureLeavesTripInProgress() {
    Instant stoppedAt = UNLOCKED.plus(Duration.ofMinutes(12)).plusSeconds(20);
    stoppedSince(stoppedAt);
    UUID dockId = UUID.randomUUID();
    Berth berth = new Berth(UUID.randomUUID(), dockId, 1, true);
    Boat boat = theBoatAtTheDock(dockId);
    when(docks.freeBerthsAt(dockId)).thenReturn(List.of(berth));
    when(docks.lockBerth(berth.id())).thenReturn(Optional.of(berth));
    when(boats.isBerthTakenByAnotherBoat(berth.id(), boatId)).thenReturn(false);
    when(boats.endTrip(boatId, berth.id(), false)).thenReturn(boat);
    doThrow(new PaymentGatewayException("gateway down", new IllegalStateException("boom")))
        .when(deposits)
        .settle(trip.id(), 750);
    clock.set(UNLOCKED.plus(Duration.ofMinutes(30)));

    assertThatThrownBy(() -> service.checkAbandoned(trip.id()))
        .isInstanceOf(PaymentGatewayException.class);

    verify(boatControl).lock("BK-001");
    verify(boatControl).unlock("BK-001");
    verify(events, never()).publishEvent(any(AbandonedTripEnded.class));
  }

  @Test
  void checkAbandonedReevaluatesUnderLock() {
    trip.end(UUID.randomUUID(), UNLOCKED.plus(Duration.ofMinutes(30)), TripPrice.NO_HOLD_FEE);
    clock.set(UNLOCKED.plus(Duration.ofMinutes(30)));

    service.checkAbandoned(trip.id());

    verifyNoInteractions(boats, boatControl, deposits);
    verify(events, never()).publishEvent(any());
  }

  @Test
  void theEndUserIsToldAfterTheCommit() {
    TripEndedNotice notice = new TripEndedNotice(trip.id(), TripEndReason.ABANDONED, 3100, 2000);

    service.onAbandonedTripEnded(new AbandonedTripEnded(CUSTOMER, notice));

    verify(notifier).tripEnded(CUSTOMER, notice);
    verifyNoInteractions(deposits);
  }

  @Test
  void aNoticeThatFailsIsLoggedNotThrown(CapturedOutput output) {
    TripEndedNotice notice = new TripEndedNotice(trip.id(), TripEndReason.ABANDONED, 3100, 2000);
    doThrow(new RuntimeException("broker down")).when(notifier).tripEnded(CUSTOMER, notice);

    service.onAbandonedTripEnded(new AbandonedTripEnded(CUSTOMER, notice));

    assertThat(output).contains("ERROR").contains(trip.id().toString()).doesNotContain(CUSTOMER);
  }
}
