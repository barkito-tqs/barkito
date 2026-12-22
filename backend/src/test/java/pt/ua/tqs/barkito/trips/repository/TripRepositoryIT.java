package pt.ua.tqs.barkito.trips.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.testcontainers.context.ImportTestcontainers;
import org.springframework.dao.DataIntegrityViolationException;
import pt.ua.tqs.barkito.PostgresTestcontainer;
import pt.ua.tqs.barkito.fleet.models.Berth;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.models.Dock;
import pt.ua.tqs.barkito.fleet.models.Position;
import pt.ua.tqs.barkito.fleet.models.TestDocks;
import pt.ua.tqs.barkito.fleet.repository.BerthRepository;
import pt.ua.tqs.barkito.fleet.repository.BoatRepository;
import pt.ua.tqs.barkito.fleet.repository.DockRepository;
import pt.ua.tqs.barkito.rules.models.RulesOfUse;
import pt.ua.tqs.barkito.trips.models.BatteryAlert;
import pt.ua.tqs.barkito.trips.models.Reservation;
import pt.ua.tqs.barkito.trips.models.Trip;
import pt.ua.tqs.barkito.trips.models.TripPrice;
import pt.ua.tqs.barkito.trips.models.TripStatus;

@DataJpaTest
@ImportTestcontainers(PostgresTestcontainer.class)
@Requirement("BRK-52")
class TripRepositoryIT {

  private static final Instant TEN_O_CLOCK = Instant.parse("2026-11-30T10:00:00Z");

  @Autowired private TripRepository trips;

  @Autowired private EntityManager entityManager;

  @Autowired private BoatRepository boats;

  @Autowired private DockRepository docks;

  @Autowired private BerthRepository berths;

  @Autowired private ReservationRepository reservations;

  private Dock dock;
  private String customer;

  @BeforeEach
  void aDockAndACustomerOfTheirOwn() {
    dock = docks.saveAndFlush(TestDocks.uniqueDock("Dock"));
    customer = "user-" + UUID.randomUUID();
  }

  private Trip aTripOf(String customerId) {
    String code = "B-" + UUID.randomUUID().toString().substring(0, 6);
    Boat boat = boats.saveAndFlush(Boat.register(code, BoatType.STANDARD, dock.id()));
    return Trip.start(
        customerId,
        boat.id(),
        BoatType.STANDARD,
        TEN_O_CLOCK,
        RulesOfUse.DEFAULT.maxTripMinutes(),
        1);
  }

  @Test
  void findsTheTripInProgressOfACustomer() {
    Trip ended = aTripOf(customer);
    ended.end(
        berths.saveAndFlush(Berth.create(dock.id(), 1)).id(),
        TEN_O_CLOCK.plusSeconds(60),
        TripPrice.NO_HOLD_FEE);
    trips.saveAndFlush(ended);
    trips.saveAndFlush(aTripOf("someone-else-" + UUID.randomUUID()));
    Trip inProgress = trips.saveAndFlush(aTripOf(customer));

    assertThat(trips.findByCustomerIdAndStatus(customer, TripStatus.IN_PROGRESS))
        .contains(inProgress);
  }

  @Test
  void aCustomerCannotHaveTwoTripsInProgress() {
    trips.saveAndFlush(aTripOf(customer));
    Trip second = aTripOf(customer);

    assertThatThrownBy(() -> trips.saveAndFlush(second))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void aCustomerStartsANewTripOnceTheLastOneEnded() {
    Trip ended = aTripOf(customer);
    ended.end(
        berths.saveAndFlush(Berth.create(dock.id(), 1)).id(),
        TEN_O_CLOCK.plusSeconds(60),
        TripPrice.NO_HOLD_FEE);
    trips.saveAndFlush(ended);

    Trip next = trips.saveAndFlush(aTripOf(customer));

    assertThat(trips.findByCustomerIdAndStatus(customer, TripStatus.IN_PROGRESS)).contains(next);
  }

  @Test
  void keepsThePassengersOfATrip() {
    String code = "B-" + UUID.randomUUID().toString().substring(0, 6);
    Boat boat = boats.saveAndFlush(Boat.register(code, BoatType.STANDARD, dock.id()));
    Trip trip =
        trips.saveAndFlush(
            Trip.start(
                customer,
                boat.id(),
                BoatType.STANDARD,
                TEN_O_CLOCK,
                RulesOfUse.DEFAULT.maxTripMinutes(),
                4));

    assertThat(trips.findById(trip.id()).orElseThrow().passengers()).isEqualTo(4);
  }

  @Test
  @Requirement("BRK-53")
  void storesWhereAndWhenATripEndedAndItsPrice() {
    Berth berth = berths.saveAndFlush(Berth.create(dock.id(), 1));
    Trip trip = aTripOf(customer);
    trip.end(berth.id(), TEN_O_CLOCK.plusSeconds(740), TripPrice.NO_HOLD_FEE);
    trips.saveAndFlush(trip);

    Trip stored = trips.findById(trip.id()).orElseThrow();

    assertThat(stored.status()).isEqualTo(TripStatus.ENDED);
    assertThat(stored.endedAt()).isEqualTo(TEN_O_CLOCK.plusSeconds(740));
    assertThat(stored.endBerthId()).isEqualTo(berth.id());
    assertThat(stored.priceCents()).isEqualTo(750);
  }

  @Test
  @Requirement("BRK-71")
  void storesTheStartDock() {
    String code = "B-" + UUID.randomUUID().toString().substring(0, 6);
    Boat boat = boats.saveAndFlush(Boat.register(code, BoatType.STANDARD, dock.id()));
    Trip trip =
        trips.saveAndFlush(
            Trip.start(
                customer,
                boat.id(),
                BoatType.STANDARD,
                TEN_O_CLOCK,
                RulesOfUse.DEFAULT.maxTripMinutes(),
                1,
                dock.id()));
    entityManager.clear();

    assertThat(trips.findById(trip.id()).orElseThrow().startDockId()).contains(dock.id());
  }

  @Test
  @Requirement("BRK-71")
  void findsTheEndedTripsWithAPriceNewestFirst() {
    Berth berth = berths.saveAndFlush(Berth.create(dock.id(), 1));
    Trip older = aTripOf(customer);
    older.end(berth.id(), TEN_O_CLOCK.plusSeconds(600), TripPrice.NO_HOLD_FEE);
    trips.saveAndFlush(older);
    Trip newer = aTripOf(customer);
    newer.end(berth.id(), TEN_O_CLOCK.plusSeconds(1200), TripPrice.NO_HOLD_FEE);
    trips.saveAndFlush(newer);
    trips.saveAndFlush(aTripOf(customer));
    Trip someoneElses = aTripOf("user-" + UUID.randomUUID());
    someoneElses.end(berth.id(), TEN_O_CLOCK.plusSeconds(900), TripPrice.NO_HOLD_FEE);
    trips.saveAndFlush(someoneElses);
    Trip beforeTheBreakdown = aTripOf(customer);
    beforeTheBreakdown.end(berth.id(), TEN_O_CLOCK.plusSeconds(1500), TripPrice.NO_HOLD_FEE);
    trips.saveAndFlush(beforeTheBreakdown);
    // A trip ended before BRK-65 kept only its total.
    entityManager
        .createNativeQuery(
            "update trip set unlock_cents = null, normal_minutes = null, minutes_cents = null,"
                + " overtime_minutes = null, overtime_cents = null, hold_fee_cents = null"
                + " where id = :id")
        .setParameter("id", beforeTheBreakdown.id())
        .executeUpdate();
    entityManager.clear();

    assertThat(
            trips.findByCustomerIdAndStatusAndUnlockCentsNotNullOrderByEndedAtDesc(
                customer, TripStatus.ENDED))
        .extracting(Trip::id)
        .containsExactly(newer.id(), older.id());
  }

  @Test
  @Requirement("BRK-49")
  void storesWhenTheBatteryAlertsWereSent() {
    Trip trip = aTripOf(customer);
    trip.markBatteryAlerts(Set.of(BatteryAlert.USER, BatteryAlert.OPERATOR), TEN_O_CLOCK);
    trips.saveAndFlush(trip);
    entityManager.clear();

    assertThat(trips.findById(trip.id()).orElseThrow().dueBatteryAlerts(5, true)).isEmpty();
  }

  @Test
  void storesTheReservationATripStartedFrom() {
    String code = "B-" + UUID.randomUUID().toString().substring(0, 6);
    Boat boat = boats.saveAndFlush(Boat.register(code, BoatType.STANDARD, dock.id()));
    Reservation reservation =
        Reservation.start(customer, boat.id(), BoatType.STANDARD, TEN_O_CLOCK);
    reservation.convert(TEN_O_CLOCK.plusSeconds(60));
    reservations.saveAndFlush(reservation);
    Trip trip =
        trips.saveAndFlush(
            Trip.start(
                reservation, TEN_O_CLOCK.plusSeconds(60), RulesOfUse.DEFAULT.maxTripMinutes(), 1));

    assertThat(trips.findById(trip.id()).orElseThrow().reservationId()).contains(reservation.id());
  }

  @Test
  @Requirement("BRK-63")
  void findIdsStationarySinceIncludesTheCutoff() {
    Instant cutoff = TEN_O_CLOCK.plusSeconds(600);
    Trip trip = aTripOf(customer);
    trip.trackPosition(new Position(40.640000, -8.650000), cutoff);
    trips.saveAndFlush(trip);
    entityManager.clear();

    assertThat(trips.findIdsStationarySince(cutoff)).containsExactly(trip.id());
  }

  @Test
  @Requirement("BRK-63")
  void findIdsStationarySinceLeavesOutLaterStopsAndTripsNeverStopped() {
    Instant cutoff = TEN_O_CLOCK.plusSeconds(600);
    Trip stoppedLater = aTripOf(customer);
    stoppedLater.trackPosition(new Position(40.640000, -8.650000), cutoff.plusSeconds(1));
    trips.saveAndFlush(stoppedLater);
    Trip neverStopped = aTripOf("user-" + UUID.randomUUID());
    trips.saveAndFlush(neverStopped);
    entityManager.clear();

    assertThat(trips.findIdsStationarySince(cutoff)).isEmpty();
  }

  @Test
  @Requirement("BRK-63")
  void findIdsStationarySinceLeavesOutEndedTrips() {
    Instant cutoff = TEN_O_CLOCK.plusSeconds(600);
    Trip ended = aTripOf(customer);
    ended.trackPosition(new Position(40.640000, -8.650000), cutoff.minusSeconds(60));
    ended.end(
        berths.saveAndFlush(Berth.create(dock.id(), 1)).id(),
        cutoff.plusSeconds(60),
        TripPrice.NO_HOLD_FEE);
    trips.saveAndFlush(ended);
    entityManager.clear();

    assertThat(trips.findIdsStationarySince(cutoff)).isEmpty();
  }
}
