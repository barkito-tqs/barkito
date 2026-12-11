package pt.ua.tqs.barkito.trips;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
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
import pt.ua.tqs.barkito.payments.models.PaymentKind;
import pt.ua.tqs.barkito.payments.port.PaymentGateway;
import pt.ua.tqs.barkito.payments.repository.PaymentRepository;
import pt.ua.tqs.barkito.trips.models.Trip;
import pt.ua.tqs.barkito.trips.models.TripEndReason;
import pt.ua.tqs.barkito.trips.models.TripStatus;
import pt.ua.tqs.barkito.trips.port.TripNotifier;
import pt.ua.tqs.barkito.trips.repository.TripRepository;

/**
 * US-15, BR16: a payment failure when a trip ends on the canal rolls the reading, the boat change,
 * the trip and the ticket back, and the end user is told only after the transaction commits.
 */
@Requirement("BRK-64")
class ImmobilisedBoatReadingIT extends ApiIntegrationTest {

  @Autowired private BoatService boats;

  @Autowired private BoatRepository boatRepository;

  @Autowired private TripRepository trips;

  @Autowired private PaymentRepository payments;

  @Autowired private TicketRepository tickets;

  @MockitoSpyBean private PaymentGateway gateway;

  @MockitoBean private TripNotifier notifier;

  @Test
  void aPaymentThatFailsLeavesTheTripAndTheBoatAsTheyWereUntilTheNextReading() {
    String user = newEndUser();
    saveCard(user);
    UUID boat = availableBoat();
    Map<String, Object> details =
        as(Role.OPERATOR).get("/api/v1/boats/{id}", boat).then().statusCode(200).extract().path("");
    String code = (String) details.get("code");
    asEndUser(user)
        .body(Map.of("unlockCode", details.get("unlockCode"), "passengers", 1))
        .post("/api/v1/trips")
        .then()
        .statusCode(201);
    UUID tripId = trips.findByCustomerIdAndStatus(user, TripStatus.IN_PROGRESS).orElseThrow().id();

    doThrow(new PaymentGatewayException("the gateway is down", new IllegalStateException("down")))
        .when(gateway)
        .capture(anyString(), anyInt(), anyString());

    assertThatThrownBy(
            () ->
                boats.recordStatus(
                    code,
                    new BoatStatus(0, null, new Position(40.64, -8.65), false, false, List.of())))
        .isInstanceOf(PaymentGatewayException.class);

    assertThat(boatRepository.findById(boat)).map(Boat::state).contains(BoatState.IN_USE);
    assertThat(trips.findById(tripId)).map(Trip::status).contains(TripStatus.IN_PROGRESS);
    // Rolled back as a whole: no ticket of any type or status was left for the boat.
    assertThat(tickets.findAll()).noneMatch(ticket -> ticket.boatId().equals(boat));
    assertThat(payments.findByTripIdAndKind(tripId, PaymentKind.CAPTURE)).isEmpty();
    verify(notifier, never()).tripEnded(any(), any());

    doCallRealMethod().when(gateway).capture(anyString(), anyInt(), anyString());
    clock.set(clock.instant().plus(Duration.ofMinutes(1)));
    boats.recordStatus(
        code, new BoatStatus(0, null, new Position(40.64, -8.65), false, false, List.of()));

    Trip ended = trips.findById(tripId).orElseThrow();
    assertThat(ended.status()).isEqualTo(TripStatus.ENDED);
    assertThat(ended.endBerthId()).isNull();
    assertThat(boatRepository.findById(boat)).map(Boat::state).contains(BoatState.TOW_REQUIRED);
    assertThat(tickets.findByBoatIdAndTypeAndStatus(boat, TicketType.TOW, TicketStatus.OPEN))
        .isPresent();
    assertThat(payments.findByTripIdAndKind(tripId, PaymentKind.CAPTURE)).isPresent();
    verify(notifier)
        .tripEnded(eq(user), argThat(notice -> notice.reason() == TripEndReason.BATTERY_EMPTY));
  }
}
