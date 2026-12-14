package pt.ua.tqs.barkito.trips;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import pt.ua.tqs.barkito.ApiIntegrationTest;
import pt.ua.tqs.barkito.accounts.models.Role;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.Position;
import pt.ua.tqs.barkito.fleet.repository.BoatRepository;
import pt.ua.tqs.barkito.maintenance.models.TicketStatus;
import pt.ua.tqs.barkito.maintenance.models.TicketType;
import pt.ua.tqs.barkito.maintenance.repository.TicketRepository;
import pt.ua.tqs.barkito.payments.models.PaymentGatewayException;
import pt.ua.tqs.barkito.payments.port.PaymentGateway;
import pt.ua.tqs.barkito.trips.application.TripService;
import pt.ua.tqs.barkito.trips.models.Trip;
import pt.ua.tqs.barkito.trips.models.TripEndReason;
import pt.ua.tqs.barkito.trips.models.TripStatus;
import pt.ua.tqs.barkito.trips.port.TripEndedNotice;
import pt.ua.tqs.barkito.trips.port.TripNotifier;
import pt.ua.tqs.barkito.trips.repository.TripRepository;

/**
 * US-14, BR15: a boat stationary for 10 minutes on the canal ends its trip abandoned inside {@link
 * TripService#checkAbandoned}'s transaction, so a settlement that fails rolls the end, the boat
 * change and the ticket back — the trip stays IN_PROGRESS and the end user is not told. On success
 * the trip ends charged until the moment it stopped, with the recovery fee of its boat type, the
 * boat waits RETURN_REQUIRED with an open RETURN ticket, and the end user is told exactly once
 * after the commit.
 */
@Requirement("BRK-63")
class AbandonedBoatIT extends ApiIntegrationTest {

  @Autowired private TripService tripService;

  @Autowired private BoatService boats;

  @Autowired private BoatRepository boatRepository;

  @Autowired private TripRepository trips;

  @Autowired private TicketRepository tickets;

  @MockitoSpyBean private PaymentGateway gateway;

  @MockitoBean private TripNotifier notifier;

  /** Starts a trip on the canal whose boat reports it stopped at {@code stopTime}. */
  private UUID aTripStationaryOnTheCanalSince(String user, Instant stopTime) {
    UUID boat = availableBoat();
    Map<String, Object> details =
        as(Role.OPERATOR).get("/api/v1/boats/{id}", boat).then().statusCode(200).extract().path("");
    String code = (String) details.get("code");
    asEndUser(user)
        .body(Map.of("unlockCode", details.get("unlockCode"), "passengers", 1))
        .post("/api/v1/trips")
        .then()
        .statusCode(201);
    clock.set(stopTime);
    boats.recordStatus(
        code, new BoatStatus(80, null, new Position(40.64, -8.65), false, false, List.of()));
    return trips.findByCustomerIdAndStatus(user, TripStatus.IN_PROGRESS).orElseThrow().id();
  }

  @Test
  void aGatewayFailureLeavesTheTripInProgress() {
    String user = newEndUser();
    saveCard(user);
    Instant stopTime = clock.instant().plus(Duration.ofMinutes(10));
    UUID tripId = aTripStationaryOnTheCanalSince(user, stopTime);
    Trip stationary = trips.findById(tripId).orElseThrow();
    Instant stationarySince = stationary.stationarySince().orElseThrow();
    UUID boat = stationary.boatId();

    doThrow(new PaymentGatewayException("the gateway is down", new IllegalStateException("down")))
        .when(gateway)
        .capture(anyString(), anyInt(), anyString());
    clock.set(stopTime.plus(Duration.ofMinutes(10)));

    assertThatThrownBy(() -> tripService.checkAbandoned(tripId))
        .isInstanceOf(PaymentGatewayException.class);

    Trip reloaded = trips.findById(tripId).orElseThrow();
    assertThat(reloaded.status()).isEqualTo(TripStatus.IN_PROGRESS);
    assertThat(reloaded.stationarySince()).contains(stationarySince);
    assertThat(boatRepository.findById(boat)).map(Boat::state).contains(BoatState.IN_USE);
    assertThat(tickets.findByBoatIdAndTypeAndStatus(boat, TicketType.RETURN, TicketStatus.OPEN))
        .isEmpty();
    verify(notifier, never()).tripEnded(any(), any());
  }

  @Test
  void anAbandonedTripEndsSettlesAndTellsTheUserOnce() {
    String user = newEndUser();
    saveCard(user);
    Instant stopTime = clock.instant().plus(Duration.ofMinutes(10));
    UUID tripId = aTripStationaryOnTheCanalSince(user, stopTime);
    Trip stationary = trips.findById(tripId).orElseThrow();
    Instant stationarySince = stationary.stationarySince().orElseThrow();
    UUID boat = stationary.boatId();

    clock.set(stopTime.plus(Duration.ofMinutes(10)));
    tripService.checkAbandoned(tripId);

    Trip ended = trips.findById(tripId).orElseThrow();
    assertThat(ended.status()).isEqualTo(TripStatus.ENDED);
    assertThat(ended.endedAt()).isEqualTo(stationarySince);
    assertThat(ended.endBerthId()).isNull();
    assertThat(boatRepository.findById(boat)).map(Boat::state).contains(BoatState.RETURN_REQUIRED);
    assertThat(tickets.findByBoatIdAndTypeAndStatus(boat, TicketType.RETURN, TicketStatus.OPEN))
        .isPresent();

    ArgumentCaptor<TripEndedNotice> notice = ArgumentCaptor.forClass(TripEndedNotice.class);
    verify(notifier, times(1)).tripEnded(anyString(), notice.capture());
    assertThat(notice.getValue().reason()).isEqualTo(TripEndReason.ABANDONED);
    assertThat(notice.getValue().recoveryFeeCents()).isEqualTo(2000);
    assertThat(notice.getValue().priceCents()).isEqualTo(ended.priceCents());
  }
}
