package pt.ua.tqs.barkito.trips;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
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
import pt.ua.tqs.barkito.payments.models.PaymentStatus;
import pt.ua.tqs.barkito.payments.port.PaymentGateway;
import pt.ua.tqs.barkito.payments.repository.PaymentRepository;
import pt.ua.tqs.barkito.trips.models.Trip;
import pt.ua.tqs.barkito.trips.models.TripStatus;
import pt.ua.tqs.barkito.trips.port.TripNotifier;
import pt.ua.tqs.barkito.trips.repository.TripRepository;

/**
 * US-15, BR16: the trip ends on the canal inside the reading's transaction, and the gateway is only
 * called after it commits, so a payment that fails can no longer charge for a trip that did not
 * end. The end user is told only when the settlement went through.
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
  void aPaymentThatFailsAfterTheCommitLeavesTheTripEndedAndUnpaid() {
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

    // The reading commits before the gateway is called: the trip really ended, so nothing rolls it
    // back and the failure is not thrown at the telemetry source.
    assertThatCode(
            () ->
                boats.recordStatus(
                    code,
                    new BoatStatus(0, null, new Position(40.64, -8.65), false, false, List.of())))
        .doesNotThrowAnyException();

    Trip ended = trips.findById(tripId).orElseThrow();
    assertThat(ended.status()).isEqualTo(TripStatus.ENDED);
    assertThat(ended.endBerthId()).isNull();
    assertThat(boatRepository.findById(boat)).map(Boat::state).contains(BoatState.TOW_REQUIRED);
    assertThat(tickets.findByBoatIdAndTypeAndStatus(boat, TicketType.TOW, TicketStatus.OPEN))
        .isPresent();
    // Nothing was charged: the debt is a PENDING capture for the operator, and the end user is not
    // told they paid anything.
    assertThat(payments.findByTripIdAndKind(tripId, PaymentKind.CAPTURE))
        .hasValueSatisfying(
            capture -> {
              assertThat(capture.status()).isEqualTo(PaymentStatus.PENDING);
              assertThat(capture.amountCents()).isEqualTo(ended.priceCents());
            });
    verify(notifier, never()).tripEnded(any(), any());

    // Another reading of the same boat changes no state, so it neither charges nor notifies again.
    doCallRealMethod().when(gateway).capture(anyString(), anyInt(), anyString());
    clock.set(clock.instant().plus(Duration.ofMinutes(1)));
    boats.recordStatus(
        code, new BoatStatus(0, null, new Position(40.64, -8.65), false, false, List.of()));

    assertThat(trips.findById(tripId)).map(Trip::status).contains(TripStatus.ENDED);
    assertThat(payments.findByTripIdAndKind(tripId, PaymentKind.CAPTURE))
        .hasValueSatisfying(
            capture -> assertThat(capture.status()).isEqualTo(PaymentStatus.PENDING));
    verify(notifier, never()).tripEnded(any(), any());
  }
}
