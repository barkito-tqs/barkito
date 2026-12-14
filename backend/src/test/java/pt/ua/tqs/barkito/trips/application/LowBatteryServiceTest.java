package pt.ua.tqs.barkito.trips.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import pt.ua.tqs.barkito.alerts.models.AlertType;
import pt.ua.tqs.barkito.alerts.models.OperatorAlert;
import pt.ua.tqs.barkito.fleet.application.DockDetails;
import pt.ua.tqs.barkito.fleet.application.DockService;
import pt.ua.tqs.barkito.fleet.application.NearestDock;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatStatusRecorded;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.models.Dock;
import pt.ua.tqs.barkito.fleet.models.Position;
import pt.ua.tqs.barkito.rules.models.RulesOfUse;
import pt.ua.tqs.barkito.trips.models.Trip;
import pt.ua.tqs.barkito.trips.models.TripStatus;
import pt.ua.tqs.barkito.trips.port.LowBatteryNotice;
import pt.ua.tqs.barkito.trips.port.LowBatteryNotice.DockAdvice;
import pt.ua.tqs.barkito.trips.port.TripNotifier;
import pt.ua.tqs.barkito.trips.repository.TripRepository;

/** US-08, BR7: the warnings sent when the battery of a boat on a trip runs low. */
@ExtendWith(MockitoExtension.class)
@Requirement("BRK-49")
class LowBatteryServiceTest {

  private static final String CUSTOMER = "user-1";
  private static final Instant NOW = Instant.parse("2026-12-10T10:30:00Z");
  private static final Position ON_THE_CANAL = new Position(40.6405, -8.6538);
  private static final Dock OLD_MARKET =
      Dock.register("Old Market", "Aveiro", new Position(40.6410, -8.6540), Dock.MAX_BERTHS);

  @Mock private TripRepository trips;
  @Mock private DockService docks;
  @Mock private TripNotifier notifier;
  @Mock private ApplicationEventPublisher events;
  @Mock private PlatformTransactionManager transactionManager;

  private LowBatteryService service;
  private UUID boatId;
  private Trip trip;

  @BeforeEach
  void aTripInProgress() {
    service =
        new LowBatteryService(
            trips,
            docks,
            notifier,
            events,
            Clock.fixed(NOW, ZoneId.of("Europe/Lisbon")),
            transactionManager);
    boatId = UUID.randomUUID();
    trip =
        Trip.start(
            CUSTOMER,
            boatId,
            BoatType.STANDARD,
            NOW.minusSeconds(600),
            RulesOfUse.DEFAULT.maxTripMinutes(),
            1,
            OLD_MARKET.id());
    lenient()
        .when(trips.findLockedByBoatIdAndStatus(boatId, TripStatus.IN_PROGRESS))
        .thenReturn(Optional.of(trip));
    lenient()
        .when(docks.nearestDockWithFreeBerth(any()))
        .thenReturn(Optional.of(new NearestDock(OLD_MARKET, 2, 150)));
    lenient()
        .when(docks.findById(OLD_MARKET.id()))
        .thenReturn(Optional.of(new DockDetails(OLD_MARKET, List.of())));
  }

  private void reading(BoatState state, int battery, Position position) {
    BoatStatus status = new BoatStatus(battery, null, position, false, false, List.of());
    Boat boat = Boat.restore(boatId, "BK-001", BoatType.STANDARD, OLD_MARKET.id(), state, status);
    service.onBoatStatusRecorded(new BoatStatusRecorded(boat));
  }

  private void readingOnATrip(int battery) {
    reading(BoatState.IN_USE, battery, ON_THE_CANAL);
  }

  private LowBatteryNotice theWarning() {
    ArgumentCaptor<LowBatteryNotice> notice = ArgumentCaptor.forClass(LowBatteryNotice.class);
    verify(notifier).lowBatteryWarning(org.mockito.ArgumentMatchers.eq(CUSTOMER), notice.capture());
    return notice.getValue();
  }

  private OperatorAlert theAlert() {
    ArgumentCaptor<OperatorAlert> alert = ArgumentCaptor.forClass(OperatorAlert.class);
    verify(events).publishEvent(alert.capture());
    return alert.getValue();
  }

  @Test
  void at20TheUserIsWarnedWithTheNearestFreeDock() {
    readingOnATrip(20);

    LowBatteryNotice notice = theWarning();
    assertThat(notice.type()).isEqualTo(LowBatteryNotice.NOTICE_TYPE);
    assertThat(notice.tripId()).isEqualTo(trip.id());
    assertThat(notice.batteryPercent()).isEqualTo(20);
    assertThat(notice.advice()).isEqualTo(DockAdvice.NEAREST_WITH_FREE_BERTH);
    assertThat(notice.dock()).isEqualTo("Old Market");
    assertThat(notice.freeBerths()).isEqualTo(2);
    verify(events, never()).publishEvent(any(OperatorAlert.class));
    verify(trips).save(trip);
  }

  @Test
  void at21NobodyIsWarned() {
    readingOnATrip(21);

    verifyNoInteractions(notifier, events);
  }

  @Test
  void at10TheOperatorIsAlerted() {
    readingOnATrip(10);

    OperatorAlert alert = theAlert();
    assertThat(alert.type()).isEqualTo(AlertType.LOW_BATTERY);
    assertThat(alert.subjectId()).isEqualTo(boatId);
    assertThat(alert.message()).isEqualTo("BK-001 at 10 % battery on a trip");
    assertThat(alert.raisedAt()).isEqualTo(NOW);
  }

  @Test
  void aWarnedTripIsNotWarnedAgain() {
    readingOnATrip(20);
    readingOnATrip(19);

    verify(notifier).lowBatteryWarning(anyString(), any(LowBatteryNotice.class));
  }

  @Test
  void aBoatWithoutATripInProgressWarnsNobody() {
    reading(BoatState.CHARGE_REQUIRED, 5, ON_THE_CANAL);

    verifyNoInteractions(trips, notifier, events);
  }

  @Test
  void anInUseBoatWhoseTripEndedMeanwhileWarnsNobody() {
    when(trips.findLockedByBoatIdAndStatus(boatId, TripStatus.IN_PROGRESS))
        .thenReturn(Optional.empty());

    readingOnATrip(5);

    verifyNoInteractions(notifier, events);
  }

  @Test
  void withNoFreeBerthTheOperatorIsAlertedAt18() {
    when(docks.nearestDockWithFreeBerth(any())).thenReturn(Optional.empty());
    when(docks.nearestDock(any())).thenReturn(Optional.of(new NearestDock(OLD_MARKET, 0, 150)));

    readingOnATrip(18);

    LowBatteryNotice notice = theWarning();
    assertThat(notice.advice()).isEqualTo(DockAdvice.NEAREST_FULL);
    assertThat(notice.dock()).isEqualTo("Old Market");
    assertThat(theAlert().message())
        .isEqualTo("BK-001 at 18 % battery and no free berth at Old Market");
  }

  @Test
  void withoutAPositionTheStartDockIsGiven() {
    reading(BoatState.IN_USE, 18, null);

    LowBatteryNotice notice = theWarning();
    assertThat(notice.advice()).isEqualTo(DockAdvice.TRIP_START);
    assertThat(notice.dock()).isEqualTo("Old Market");
  }

  @Test
  void withoutAPositionOrStartDockNoDockIsGiven() {
    trip =
        Trip.start(
            CUSTOMER,
            boatId,
            BoatType.STANDARD,
            NOW.minusSeconds(600),
            RulesOfUse.DEFAULT.maxTripMinutes(),
            1);
    when(trips.findLockedByBoatIdAndStatus(boatId, TripStatus.IN_PROGRESS))
        .thenReturn(Optional.of(trip));

    reading(BoatState.IN_USE, 18, null);

    LowBatteryNotice notice = theWarning();
    assertThat(notice.advice()).isEqualTo(DockAdvice.NONE);
    assertThat(notice.dock()).isNull();
  }

  @Test
  void aFailureIsLoggedAndDoesNotFailTheReading() {
    when(trips.findLockedByBoatIdAndStatus(boatId, TripStatus.IN_PROGRESS))
        .thenThrow(new IllegalStateException("broken"));

    assertThatCode(() -> readingOnATrip(5)).doesNotThrowAnyException();
    verifyNoInteractions(notifier, events);
  }

  @Test
  void theUserIsNotWarnedWhenTheMarkIsNotStored() {
    doThrow(new DataIntegrityViolationException("flush failed"))
        .when(transactionManager)
        .commit(any());

    readingOnATrip(20);

    verifyNoInteractions(notifier);
  }
}
