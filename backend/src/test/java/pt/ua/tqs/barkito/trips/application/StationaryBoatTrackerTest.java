package pt.ua.tqs.barkito.trips.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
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
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatStatusRecorded;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.models.Position;
import pt.ua.tqs.barkito.rules.models.RulesOfUse;
import pt.ua.tqs.barkito.trips.models.Trip;
import pt.ua.tqs.barkito.trips.models.TripStatus;
import pt.ua.tqs.barkito.trips.repository.TripRepository;

/** BR15: tracking how long a boat on a trip has been stationary, from each telemetry reading. */
@ExtendWith(MockitoExtension.class)
@Requirement("BRK-63")
class StationaryBoatTrackerTest {

  private static final String CUSTOMER = "user-1";
  private static final Instant NOW = Instant.parse("2026-12-14T10:30:00Z");
  private static final Position ON_THE_CANAL = new Position(40.6405, -8.6538);

  @Mock private TripRepository trips;
  @Mock private PlatformTransactionManager transactionManager;

  private StationaryBoatTracker tracker;
  private UUID boatId;
  private Trip trip;

  @BeforeEach
  void aTripInProgress() {
    tracker =
        new StationaryBoatTracker(
            trips, Clock.fixed(NOW, ZoneId.of("Europe/Lisbon")), transactionManager);
    boatId = UUID.randomUUID();
    trip =
        Trip.start(
            CUSTOMER,
            boatId,
            BoatType.STANDARD,
            NOW.minusSeconds(600),
            RulesOfUse.DEFAULT.maxTripMinutes(),
            1);
    lenient()
        .when(trips.findLockedByBoatIdAndStatus(boatId, TripStatus.IN_PROGRESS))
        .thenReturn(Optional.of(trip));
  }

  private void reading(BoatState state, Position position) {
    BoatStatus status = new BoatStatus(80, null, position, false, false, List.of());
    Boat boat = Boat.restore(boatId, "BK-001", BoatType.STANDARD, UUID.randomUUID(), state, status);
    tracker.onBoatStatusRecorded(new BoatStatusRecorded(boat));
  }

  @Test
  void tracksTheTripOfAnInUseBoat() {
    reading(BoatState.IN_USE, ON_THE_CANAL);

    assertThat(trip.stationarySince()).contains(NOW);
    verify(trips).save(trip);
  }

  @Test
  void ignoresBoatsNotInUse() {
    reading(BoatState.RESERVED, ON_THE_CANAL);

    verifyNoInteractions(trips);
  }

  @Test
  void ignoresAnInUseBoatWithNoTripInProgress() {
    when(trips.findLockedByBoatIdAndStatus(boatId, TripStatus.IN_PROGRESS))
        .thenReturn(Optional.empty());

    reading(BoatState.IN_USE, ON_THE_CANAL);

    verify(trips, never()).save(any(Trip.class));
  }

  @Test
  void logsAndSwallowsFailures() {
    when(trips.findLockedByBoatIdAndStatus(boatId, TripStatus.IN_PROGRESS))
        .thenThrow(new IllegalStateException("broken"));

    assertThatCode(() -> reading(BoatState.IN_USE, ON_THE_CANAL)).doesNotThrowAnyException();
  }
}
