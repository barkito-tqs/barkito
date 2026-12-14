package pt.ua.tqs.barkito.trips.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.application.DockDetails;
import pt.ua.tqs.barkito.fleet.application.DockService;
import pt.ua.tqs.barkito.fleet.application.NearestDock;
import pt.ua.tqs.barkito.fleet.models.Berth;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatProblemReported;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.models.Dock;
import pt.ua.tqs.barkito.fleet.models.Position;
import pt.ua.tqs.barkito.fleet.models.ProblemCategory;
import pt.ua.tqs.barkito.payments.application.DepositService;
import pt.ua.tqs.barkito.payments.models.PaymentGatewayException;
import pt.ua.tqs.barkito.rules.models.RulesOfUse;
import pt.ua.tqs.barkito.trips.models.Reservation;
import pt.ua.tqs.barkito.trips.models.Trip;
import pt.ua.tqs.barkito.trips.models.TripStatus;
import pt.ua.tqs.barkito.trips.port.BoatCommandRejectedException;
import pt.ua.tqs.barkito.trips.port.BoatControl;
import pt.ua.tqs.barkito.trips.port.TripNotifier;
import pt.ua.tqs.barkito.trips.repository.ReservationRepository;
import pt.ua.tqs.barkito.trips.repository.TripRepository;

/** US-13: ending a trip at a dock. */
@ExtendWith(MockitoExtension.class)
@Requirement("BRK-53")
class TripServiceTest {

  private static final String CUSTOMER = "user-1";
  private static final Instant UNLOCKED = Instant.parse("2026-11-30T10:00:00Z");
  private static final Instant ENDED = Instant.parse("2026-11-30T10:12:20Z");
  private static final UUID BERTH = UUID.randomUUID();
  private static final int PRICE_OF_12_MIN_20_S = 750;
  private static final int HOLD_FEE_OF_4_MIN_20_S = 125;
  private static final UUID DOCK = UUID.randomUUID();
  private static final Position ON_THE_CANAL = new Position(40.6365, -8.6430);
  private static final Position DOCK_POSITION = new Position(40.6418, -8.6646);
  private static final Dock OLD_MARKET = new Dock(DOCK, "Old Market", null, DOCK_POSITION, 1);

  @Mock private TripRepository trips;

  @Mock private ReservationRepository reservations;

  @Mock private BoatService boats;

  @Mock private BoatControl boatControl;

  @Mock private DepositService deposits;

  @Mock private DockService docks;

  @Mock private TripNotifier notifier;

  @Mock private ApplicationEventPublisher events;

  private final Clock clock = Clock.fixed(ENDED, ZoneId.of("Europe/Lisbon"));
  private TripService service;
  private Boat boat;
  private Trip trip;

  @BeforeEach
  void aCustomerOnATripInABoatMooredInABerth() {
    service =
        new TripService(
            trips, reservations, boats, docks, boatControl, deposits, notifier, clock, events);
    BoatStatus moored = new BoatStatus(80, DOCK, null, true, true, List.of());
    boat =
        Boat.restore(
            UUID.randomUUID(),
            "T-01",
            BoatType.STANDARD,
            UUID.randomUUID(),
            BoatState.IN_USE,
            moored);
    trip =
        Trip.start(
            CUSTOMER,
            boat.id(),
            BoatType.STANDARD,
            UNLOCKED,
            RulesOfUse.DEFAULT.maxTripMinutes(),
            1);
    lenient()
        .when(trips.findByCustomerIdAndStatus(CUSTOMER, TripStatus.IN_PROGRESS))
        .thenReturn(Optional.of(trip));
    lenient()
        .when(trips.findLockedByCustomerIdAndStatus(CUSTOMER, TripStatus.IN_PROGRESS))
        .thenReturn(Optional.of(trip));
    lenient().when(trips.saveAndFlush(any(Trip.class))).thenAnswer(call -> call.getArgument(0));
    lenient().when(boats.findById(boat.id())).thenReturn(Optional.of(boat));
    theDockHas(new Berth(BERTH, DOCK, 1, true));
    lenient()
        .when(boats.endTrip(boat.id(), BERTH, false))
        .thenAnswer(
            call -> {
              boat.endTrip(BERTH, false);
              return boat;
            });
  }

  private void theDockHas(Berth berth) {
    lenient()
        .when(docks.lockDock(DOCK))
        .thenReturn(Optional.of(new DockDetails(OLD_MARKET, List.of(berth))));
  }

  @Test
  void endingATripRecordsTheBerthTheTimeAndThePrice() {
    TripDetails ended = service.endCurrentTrip(CUSTOMER, BERTH, null, null);

    assertThat(ended.trip().status()).isEqualTo(TripStatus.ENDED);
    assertThat(ended.trip().endBerthId()).isEqualTo(BERTH);
    assertThat(ended.trip().endedAt()).isEqualTo(ENDED);
    assertThat(ended.trip().priceCents()).isEqualTo(PRICE_OF_12_MIN_20_S);
    assertThat(ended.boat().state()).isEqualTo(BoatState.AVAILABLE);
  }

  @Test
  void endingATripLocksTheBoatAndSettlesThePriceFromTheDeposit() {
    service.endCurrentTrip(CUSTOMER, BERTH, null, null);

    verify(boatControl).lock("T-01");
    verify(deposits).settle(trip.id(), PRICE_OF_12_MIN_20_S);
  }

  /** The lock comes before the payment, so a boat that refuses it is never charged for. */
  @Test
  void aBoatThatRefusesTheLockSettlesNothing() {
    doThrow(new BoatCommandRejectedException("T-01", "lock", "NOT_AT_HUB"))
        .when(boatControl)
        .lock("T-01");

    assertThatThrownBy(() -> service.endCurrentTrip(CUSTOMER, BERTH, null, null))
        .isInstanceOf(BoatCommandRejectedException.class);
    verify(deposits, never()).settle(any(), anyInt());
  }

  /**
   * The boat is locked before the payment; when the payment then fails, the trip goes on, so the
   * boat is unlocked again instead of leaving the end user on a locked boat.
   */
  @Test
  void aPaymentThatFailsAfterTheLockUnlocksTheBoatAgain() {
    doThrow(new PaymentGatewayException("gateway down", new RuntimeException()))
        .when(deposits)
        .settle(trip.id(), PRICE_OF_12_MIN_20_S);

    assertThatThrownBy(() -> service.endCurrentTrip(CUSTOMER, BERTH, null, null))
        .isInstanceOf(PaymentGatewayException.class);
    InOrder commands = inOrder(boatControl);
    commands.verify(boatControl).lock("T-01");
    commands.verify(boatControl).unlock("T-01");
  }

  @Test
  @Requirement("BRK-56")
  void aTripFromAReservationSettlesItsPricePlusTheHoldFee() {
    Reservation reservation = Reservation.start(CUSTOMER, boat.id(), BoatType.STANDARD, UNLOCKED);
    reservation.convert(UNLOCKED.plusSeconds(260));
    Trip fromReservation =
        Trip.start(reservation, UNLOCKED, RulesOfUse.DEFAULT.maxTripMinutes(), 1);
    when(trips.findLockedByCustomerIdAndStatus(CUSTOMER, TripStatus.IN_PROGRESS))
        .thenReturn(Optional.of(fromReservation));
    when(reservations.findById(reservation.id())).thenReturn(Optional.of(reservation));

    service.endCurrentTrip(CUSTOMER, BERTH, null, null);

    verify(deposits).settle(fromReservation.id(), PRICE_OF_12_MIN_20_S + HOLD_FEE_OF_4_MIN_20_S);
  }

  @Test
  void withoutATripInProgressNothingIsEndedLockedOrCharged() {
    when(trips.findLockedByCustomerIdAndStatus(CUSTOMER, TripStatus.IN_PROGRESS))
        .thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.endCurrentTrip(CUSTOMER, BERTH, null, null))
        .isInstanceOf(NoTripInProgressException.class);
    verify(boats, never()).endTrip(any(), any(), anyBoolean());
    verify(boatControl, never()).lock(any());
    verify(deposits, never()).settle(any(), anyInt());
  }

  @Test
  void theTripInProgressIsShownWithItsBoat() {
    assertThat(service.currentTrip(CUSTOMER)).contains(new TripDetails(trip, boat));
  }

  private void theBoatReports(UUID dockId, Position position) {
    boat.applyStatus(new BoatStatus(80, dockId, position, false, true, List.of()));
  }

  private TripEndRefusedException refusal() {
    try {
      service.endCurrentTrip(CUSTOMER, BERTH, null, null);
    } catch (TripEndRefusedException e) {
      return e;
    }
    throw new AssertionError("the end of the trip was not refused");
  }

  private void nothingWasEndedLockedOrCharged() {
    assertThat(trip.status()).isEqualTo(TripStatus.IN_PROGRESS);
    verify(boats, never()).endTrip(any(), any(), anyBoolean());
    verify(boatControl, never()).lock(any());
    verify(deposits, never()).settle(any(), anyInt());
  }

  @Test
  void endingATripMoorsTheBoatInTheBerthTheUserChose() {
    TripDetails ended = service.endCurrentTrip(CUSTOMER, BERTH, null, null);

    assertThat(ended.boat().berthId()).contains(BERTH);
  }

  @Test
  void aBoatNotAtADockIsShownTheNearestDockWithAFreeBerth() {
    theBoatReports(null, ON_THE_CANAL);
    NearestDock nearest = new NearestDock(OLD_MARKET, 2, 1900);
    when(docks.nearestDockWithFreeBerth(ON_THE_CANAL)).thenReturn(Optional.of(nearest));

    TripEndRefusedException refused = refusal();

    assertThat(refused.reason()).isEqualTo(TripEndRefusal.NOT_MOORED);
    assertThat(refused.nearestDock()).contains(nearest);
    nothingWasEndedLockedOrCharged();
  }

  @Test
  void aBoatWithoutTelemetryIsNotMooredAndHasNoNearestDock() {
    Boat silent =
        Boat.restore(
            boat.id(), "T-01", BoatType.STANDARD, UUID.randomUUID(), BoatState.IN_USE, null);
    when(boats.findById(boat.id())).thenReturn(Optional.of(silent));

    TripEndRefusedException refused = refusal();

    assertThat(refused.reason()).isEqualTo(TripEndRefusal.NOT_MOORED);
    assertThat(refused.nearestDock()).isEmpty();
    nothingWasEndedLockedOrCharged();
  }

  private void theDockIsFull(boolean full) {
    lenient().when(boats.isDockFullForBoat(OLD_MARKET, boat.id())).thenReturn(full);
  }

  /** The berth's own failure comes first, whether or not the dock is full. */
  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void aBerthOutOfServiceIsRefusedMeasuringFromItsDock(boolean dockFull) {
    theDockHas(new Berth(BERTH, DOCK, 2, false));
    theDockIsFull(dockFull);

    TripEndRefusedException refused = refusal();

    assertThat(refused.reason()).isEqualTo(TripEndRefusal.BERTH_NOT_IN_SERVICE);
    verify(docks).nearestDockWithFreeBerth(DOCK_POSITION);
    nothingWasEndedLockedOrCharged();
  }

  @Test
  void aBerthOfAnotherDockIsRefusedMeasuringFromTheBoatsDock() {
    UUID elsewhere = UUID.randomUUID();
    TripEndRefusedException refused;
    try {
      service.endCurrentTrip(CUSTOMER, elsewhere, null, null);
      throw new AssertionError("the end of the trip was not refused");
    } catch (TripEndRefusedException e) {
      refused = e;
    }

    assertThat(refused.reason()).isEqualTo(TripEndRefusal.WRONG_DOCK);
    verify(docks).nearestDockWithFreeBerth(DOCK_POSITION);
    nothingWasEndedLockedOrCharged();
  }

  @Test
  void aBerthThatDoesNotExistIsOfAnotherDock() {
    UUID unknown = UUID.randomUUID();

    assertThatThrownBy(() -> service.endCurrentTrip(CUSTOMER, unknown, null, null))
        .isInstanceOf(TripEndRefusedException.class)
        .extracting(e -> ((TripEndRefusedException) e).reason())
        .isEqualTo(TripEndRefusal.WRONG_DOCK);
    nothingWasEndedLockedOrCharged();
  }

  @Test
  @Requirement("BRK-69")
  void aDockAtItsBerthLimitIsRefusedMeasuringFromTheDock() {
    theDockIsFull(true);

    TripEndRefusedException refused = refusal();

    assertThat(refused.reason()).isEqualTo(TripEndRefusal.DOCK_FULL);
    assertThat(refused).hasMessage("This dock is full. End your trip at another dock.");
    verify(docks).nearestDockWithFreeBerth(DOCK_POSITION);
    nothingWasEndedLockedOrCharged();
  }

  @Test
  void aBerthAnotherBoatIsMooredInIsRefused() {
    when(boats.isBerthTakenByAnotherBoat(BERTH, boat.id())).thenReturn(true);

    assertThat(refusal().reason()).isEqualTo(TripEndRefusal.BERTH_TAKEN);
    nothingWasEndedLockedOrCharged();
  }

  // --- US-38: a problem reported when ending the trip ---

  private void theBoatGoesToRepairWhenAProblemIsReported() {
    when(boats.endTrip(boat.id(), BERTH, true))
        .thenAnswer(
            call -> {
              boat.endTrip(BERTH, true);
              return boat;
            });
  }

  @Requirement("BRK-61")
  @Test
  void aReportedProblemSendsTheBoatToRepairAndIsAnnounced() {
    theBoatGoesToRepairWhenAProblemIsReported();

    TripDetails ended = service.endCurrentTrip(CUSTOMER, BERTH, ProblemCategory.ENGINE, "Noisy");

    assertThat(ended.boat().state()).isEqualTo(BoatState.REPAIR_REQUIRED);
    verify(events)
        .publishEvent(new BoatProblemReported(boat.id(), ProblemCategory.ENGINE, "Noisy"));
  }

  @Requirement("BRK-61")
  @Test
  void withoutAProblemNothingIsAnnounced() {
    service.endCurrentTrip(CUSTOMER, BERTH, null, null);

    verify(boats).endTrip(boat.id(), BERTH, false);
    verify(events, never()).publishEvent(any(BoatProblemReported.class));
  }

  @Requirement("BRK-61")
  @Test
  void aReportedProblemDoesNotChangeThePrice() {
    theBoatGoesToRepairWhenAProblemIsReported();

    TripDetails ended = service.endCurrentTrip(CUSTOMER, BERTH, ProblemCategory.HULL, null);

    assertThat(ended.trip().priceCents()).isEqualTo(PRICE_OF_12_MIN_20_S);
    verify(deposits).settle(trip.id(), PRICE_OF_12_MIN_20_S);
  }

  @Requirement("BRK-61")
  @Test
  void aRefusedEndPublishesNoProblem() {
    when(boats.isBerthTakenByAnotherBoat(BERTH, boat.id())).thenReturn(true);

    assertThatThrownBy(
            () -> service.endCurrentTrip(CUSTOMER, BERTH, ProblemCategory.ENGINE, "Noisy"))
        .isInstanceOf(TripEndRefusedException.class);
    verify(events, never()).publishEvent(any(BoatProblemReported.class));
  }
}
