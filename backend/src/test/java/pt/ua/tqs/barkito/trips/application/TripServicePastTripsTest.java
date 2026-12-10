package pt.ua.tqs.barkito.trips.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.application.DockService;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.payments.application.DepositService;
import pt.ua.tqs.barkito.rules.models.RulesOfUse;
import pt.ua.tqs.barkito.trips.models.Trip;
import pt.ua.tqs.barkito.trips.models.TripPrice;
import pt.ua.tqs.barkito.trips.models.TripStatus;
import pt.ua.tqs.barkito.trips.port.BoatControl;
import pt.ua.tqs.barkito.trips.port.TripNotifier;
import pt.ua.tqs.barkito.trips.repository.ReservationRepository;
import pt.ua.tqs.barkito.trips.repository.TripRepository;

/** US-29: the past trips of an end user, with the docks they went from and to. */
@ExtendWith(MockitoExtension.class)
@Requirement("BRK-71")
class TripServicePastTripsTest {

  private static final String CUSTOMER = "user-1";
  private static final Instant TEN = Instant.parse("2026-12-09T10:00:00Z");
  private static final UUID OLD_MARKET = UUID.randomUUID();
  private static final UUID UNIVERSITY = UUID.randomUUID();
  private static final UUID UNIVERSITY_BERTH = UUID.randomUUID();

  @Mock private TripRepository trips;
  @Mock private ReservationRepository reservations;
  @Mock private BoatService boats;
  @Mock private DockService docks;
  @Mock private BoatControl boatControl;
  @Mock private DepositService deposits;
  @Mock private TripNotifier notifier;
  @Mock private ApplicationEventPublisher events;

  private TripService service;
  private Boat boat;

  @BeforeEach
  void aBoatAndTwoDocks() {
    service =
        new TripService(
            trips,
            reservations,
            boats,
            docks,
            boatControl,
            deposits,
            notifier,
            Clock.fixed(TEN, ZoneId.of("Europe/Lisbon")),
            events);
    boat = Boat.register("T-01", BoatType.STANDARD, OLD_MARKET);
    lenient().when(boats.findAllById(anyCollection())).thenReturn(List.of(boat));
    lenient()
        .when(docks.docksOfBerths(anyCollection()))
        .thenReturn(Map.of(UNIVERSITY_BERTH, UNIVERSITY));
    lenient()
        .when(docks.dockNames(anyCollection()))
        .thenReturn(Map.of(OLD_MARKET, "Old Market", UNIVERSITY, "University"));
  }

  private Trip anEndedTrip(UUID startDock, int startedMinutesAgo) {
    Instant started = TEN.minus(Duration.ofMinutes(startedMinutesAgo));
    Trip trip =
        Trip.start(
            CUSTOMER,
            boat.id(),
            BoatType.STANDARD,
            started,
            RulesOfUse.DEFAULT.maxTripMinutes(),
            1,
            startDock);
    trip.end(UNIVERSITY_BERTH, started.plus(Duration.ofMinutes(12)), TripPrice.NO_HOLD_FEE);
    return trip;
  }

  private void theCustomerHas(Trip... ended) {
    when(trips.findByCustomerIdAndStatusAndUnlockCentsNotNullOrderByEndedAtDesc(
            CUSTOMER, TripStatus.ENDED))
        .thenReturn(List.of(ended));
  }

  @Test
  void listsOnlyTheEndedTripsOfTheCustomer() {
    Trip newer = anEndedTrip(OLD_MARKET, 30);
    Trip older = anEndedTrip(OLD_MARKET, 90);
    theCustomerHas(newer, older);

    List<PastTrip> past = service.pastTrips(CUSTOMER);

    assertThat(past).extracting(PastTrip::trip).containsExactly(newer, older);
  }

  @Test
  void namesTheStartAndEndDocks() {
    theCustomerHas(anEndedTrip(OLD_MARKET, 30));

    PastTrip past = service.pastTrips(CUSTOMER).getFirst();

    assertThat(past.boatCode()).isEqualTo("T-01");
    assertThat(past.startDock()).isEqualTo("Old Market");
    assertThat(past.endDock()).isEqualTo("University");
  }

  @Test
  void anUnknownStartDockIsNull() {
    theCustomerHas(anEndedTrip(null, 30));

    assertThat(service.pastTrips(CUSTOMER).getFirst().startDock()).isNull();
  }

  @Test
  void aTripEndedWithoutABerthHasNoEndDock() {
    // No trip ends outside a berth yet; BRK-63 and BRK-64 will end trips on the canal.
    Trip onTheCanal = mock(Trip.class);
    when(onTheCanal.boatId()).thenReturn(boat.id());
    when(onTheCanal.startDockId()).thenReturn(Optional.of(OLD_MARKET));
    when(onTheCanal.endBerthId()).thenReturn(null);
    theCustomerHas(onTheCanal);

    PastTrip past = service.pastTrips(CUSTOMER).getFirst();

    assertThat(past.startDock()).isEqualTo("Old Market");
    assertThat(past.endDock()).isNull();
  }

  @Test
  void readsTheBoatsAndDocksOnce() {
    theCustomerHas(anEndedTrip(OLD_MARKET, 30), anEndedTrip(UNIVERSITY, 90));

    service.pastTrips(CUSTOMER);

    verify(boats, times(1)).findAllById(anyCollection());
    verify(docks, times(1)).docksOfBerths(anyCollection());
    verify(docks, times(1)).dockNames(anyCollection());
  }

  @Test
  void noTripsIsAnEmptyList() {
    theCustomerHas();

    assertThat(service.pastTrips(CUSTOMER)).isEmpty();
    verifyNoInteractions(boats, docks);
  }
}
