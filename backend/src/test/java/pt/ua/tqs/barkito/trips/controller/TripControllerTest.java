package pt.ua.tqs.barkito.trips.controller;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static pt.ua.tqs.barkito.accounts.adapter.security.TestRoles.as;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import pt.ua.tqs.barkito.accounts.adapter.security.SecuredWebMvcTestConfig;
import pt.ua.tqs.barkito.accounts.application.CustomerService;
import pt.ua.tqs.barkito.accounts.models.Role;
import pt.ua.tqs.barkito.fleet.application.DockService;
import pt.ua.tqs.barkito.fleet.models.Berth;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatProblemReported;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatTransitionRefusedException;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.models.Position;
import pt.ua.tqs.barkito.fleet.models.ProblemCategory;
import pt.ua.tqs.barkito.payments.models.DepositDeclinedException;
import pt.ua.tqs.barkito.payments.models.PaymentGatewayException;
import pt.ua.tqs.barkito.rules.models.RulesOfUse;
import pt.ua.tqs.barkito.trips.application.ActiveBoatExistsException;
import pt.ua.tqs.barkito.trips.application.BoatNotBookableException;
import pt.ua.tqs.barkito.trips.application.BoatReservedException;
import pt.ua.tqs.barkito.trips.application.NotTheReservedBoatException;
import pt.ua.tqs.barkito.trips.application.PastTrip;
import pt.ua.tqs.barkito.trips.application.ReservationNotActiveException;
import pt.ua.tqs.barkito.trips.application.TooManyUnlockAttemptsException;
import pt.ua.tqs.barkito.trips.application.TripDetails;
import pt.ua.tqs.barkito.trips.application.TripService;
import pt.ua.tqs.barkito.trips.application.UnknownUnlockCodeException;
import pt.ua.tqs.barkito.trips.application.UnlockRefusedException;
import pt.ua.tqs.barkito.trips.application.UnlockService;
import pt.ua.tqs.barkito.trips.models.ReservationExpiredException;
import pt.ua.tqs.barkito.trips.models.Trip;
import pt.ua.tqs.barkito.trips.models.TripPrice;
import pt.ua.tqs.barkito.trips.port.BoatCommandRejectedException;
import pt.ua.tqs.barkito.trips.port.BoatCommandTimeoutException;

/** Answers the Cucumber scenarios cannot provoke on demand (US-13). */
@WebMvcTest(TripController.class)
@Import(SecuredWebMvcTestConfig.class)
@Requirement("BRK-52")
class TripControllerTest {

  private static final String CUSTOMER = "user-42";

  private static final UUID BERTH = UUID.fromString("0f8fad5b-d9cb-469f-a165-70867728950e");

  @Autowired private MockMvc mockMvc;

  /** Resolves the end user of the token; the controller tests do not reach the database. */
  @MockitoBean private CustomerService customers;

  @MockitoBean private TripService trips;

  @MockitoBean private DockService docks;

  @MockitoBean private UnlockService unlocks;

  /**
   * A telemetry reading changed the boat while its trip was ending, so nothing was ended; the user
   * is told to try again instead of getting a 500.
   */
  @Test
  @Requirement("BRK-53")
  void aBoatChangedWhileItsTripEndsIsAConflictToRetry() throws Exception {
    when(trips.endCurrentTrip(CUSTOMER, BERTH, null, null))
        .thenThrow(new ObjectOptimisticLockingFailureException(Boat.class, "boat-id"));

    mockMvc
        .perform(endTrip("{\"berthId\":\"%s\"}".formatted(BERTH)))
        .andExpect(status().isConflict())
        .andExpect(
            jsonPath("$.detail").value("The boat changed while the trip was ending. Try again."));
  }

  /** The boat refused the lock, so the trip did not end. */
  @Test
  @Requirement("BRK-53")
  void aBoatThatRefusesTheLockIsAConflict() throws Exception {
    when(trips.endCurrentTrip(CUSTOMER, BERTH, null, null))
        .thenThrow(new BoatCommandRejectedException("T-01", "lock", "NOT_AT_HUB"));

    mockMvc
        .perform(endTrip("{\"berthId\":\"%s\"}".formatted(BERTH)))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.reason").value("NOT_AT_HUB"))
        .andExpect(
            jsonPath("$.detail").value("The boat did not carry out the command. Try again."));
  }

  /** The boat did not answer the lock, so the trip did not end and the user can try again. */
  @Test
  @Requirement("BRK-53")
  void aBoatThatDoesNotAnswerTheLockIsAGatewayTimeout() throws Exception {
    when(trips.endCurrentTrip(CUSTOMER, BERTH, null, null))
        .thenThrow(new BoatCommandTimeoutException("T-01", "lock"));

    mockMvc
        .perform(endTrip("{\"berthId\":\"%s\"}".formatted(BERTH)))
        .andExpect(status().isGatewayTimeout())
        .andExpect(jsonPath("$.detail").value("The boat did not answer. Try again."));
  }

  /** BR14: the end user chooses the berth the trip ends in. */
  @Test
  @Requirement("BRK-53")
  void theTripEndsInTheBerthTheUserChose() throws Exception {
    Boat boat = Boat.register("T-01", BoatType.STANDARD, UUID.randomUUID());
    Trip trip =
        Trip.start(
            CUSTOMER,
            boat.id(),
            BoatType.STANDARD,
            Instant.EPOCH,
            RulesOfUse.DEFAULT.maxTripMinutes(),
            1);
    when(trips.endCurrentTrip(CUSTOMER, BERTH, null, null)).thenReturn(new TripDetails(trip, boat));

    mockMvc.perform(endTrip("{\"berthId\":\"%s\"}".formatted(BERTH))).andExpect(status().isOk());

    verify(trips).endCurrentTrip(CUSTOMER, BERTH, null, null);
  }

  /** BR4: the trip shows how many people are on board. */
  @Test
  @Requirement("BRK-53")
  void theTripShowsItsPassengers() throws Exception {
    Boat boat = Boat.register("T-01", BoatType.STANDARD, UUID.randomUUID());
    Trip trip =
        Trip.start(
            CUSTOMER,
            boat.id(),
            BoatType.STANDARD,
            Instant.EPOCH,
            RulesOfUse.DEFAULT.maxTripMinutes(),
            4);
    when(trips.endCurrentTrip(CUSTOMER, BERTH, null, null)).thenReturn(new TripDetails(trip, boat));

    mockMvc
        .perform(endTrip("{\"berthId\":\"%s\"}".formatted(BERTH)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.passengers").value(4))
        .andExpect(jsonPath("$.unlockCode").doesNotExist());
  }

  @Test
  @Requirement("BRK-53")
  void endingATripWithoutABerthIsRefusedWith400() throws Exception {
    mockMvc.perform(endTrip("{}")).andExpect(status().isBadRequest());

    verifyNoInteractions(trips);
  }

  private static MockHttpServletRequestBuilder endTrip(String body) {
    return post("/api/v1/trips/current/end")
        .contentType(MediaType.APPLICATION_JSON)
        .content(body)
        .with(as(Role.END_USER, CUSTOMER));
  }

  /**
   * BR14: the trip in progress shows the dock the boat is at and its free berths to choose from.
   */
  @Test
  @Requirement("BRK-53")
  void theTripInProgressShowsTheFreeBerthsOfTheDockTheBoatIsAt() throws Exception {
    UUID dock = UUID.randomUUID();
    Boat boat =
        Boat.restore(
            UUID.randomUUID(),
            "T-01",
            BoatType.STANDARD,
            dock,
            BoatState.IN_USE,
            new BoatStatus(80, dock, null, false, false, List.of()));
    Trip trip =
        Trip.start(
            CUSTOMER,
            boat.id(),
            BoatType.STANDARD,
            Instant.EPOCH,
            RulesOfUse.DEFAULT.maxTripMinutes(),
            1);
    when(trips.currentTrip(CUSTOMER)).thenReturn(Optional.of(new TripDetails(trip, boat)));
    when(docks.freeBerthsAt(dock)).thenReturn(List.of(new Berth(BERTH, dock, 2, true)));

    mockMvc
        .perform(get("/api/v1/trips/current").with(as(Role.END_USER, CUSTOMER)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.dockId").value(dock.toString()))
        .andExpect(jsonPath("$.freeBerths[0].id").value(BERTH.toString()))
        .andExpect(jsonPath("$.freeBerths[0].number").value(2));
  }

  @Test
  @Requirement("BRK-53")
  void aBoatOnTheCanalHasNoDockAndNoBerthsToChoose() throws Exception {
    Boat boat =
        Boat.restore(
            UUID.randomUUID(),
            "T-01",
            BoatType.STANDARD,
            UUID.randomUUID(),
            BoatState.IN_USE,
            new BoatStatus(80, null, null, false, false, List.of()));
    Trip trip =
        Trip.start(
            CUSTOMER,
            boat.id(),
            BoatType.STANDARD,
            Instant.EPOCH,
            RulesOfUse.DEFAULT.maxTripMinutes(),
            1);
    when(trips.currentTrip(CUSTOMER)).thenReturn(Optional.of(new TripDetails(trip, boat)));

    mockMvc
        .perform(get("/api/v1/trips/current").with(as(Role.END_USER, CUSTOMER)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.dockId").doesNotExist())
        .andExpect(jsonPath("$.freeBerths").isEmpty());
  }

  // --- US-12: unlock a boat with the code below its QR code ---

  private static MockHttpServletRequestBuilder unlock(String body) {
    return post("/api/v1/trips")
        .contentType(MediaType.APPLICATION_JSON)
        .content(body)
        .with(as(Role.END_USER, CUSTOMER));
  }

  private static String unlockBody(String code, int passengers) {
    return "{\"unlockCode\":\"%s\",\"passengers\":%d}".formatted(code, passengers);
  }

  private void unlockingThrows(RuntimeException e) {
    when(unlocks.unlock(CUSTOMER, "722692", 2)).thenThrow(e);
  }

  @Test
  void unlockingABoatStartsATripAndAnswers201() throws Exception {
    Boat boat = Boat.register("T-01", BoatType.STANDARD, UUID.randomUUID());
    Trip trip =
        Trip.start(
            CUSTOMER,
            boat.id(),
            BoatType.STANDARD,
            Instant.EPOCH,
            RulesOfUse.DEFAULT.maxTripMinutes(),
            2);
    when(unlocks.unlock(CUSTOMER, "722692", 2)).thenReturn(new TripDetails(trip, boat));

    mockMvc
        .perform(unlock(unlockBody("722692", 2)))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").value(trip.id().toString()))
        .andExpect(jsonPath("$.passengers").value(2))
        .andExpect(jsonPath("$.unlockCode").doesNotExist());
  }

  @Test
  void spacesAroundTheCodeAreIgnored() throws Exception {
    Boat boat = Boat.register("T-01", BoatType.STANDARD, UUID.randomUUID());
    Trip trip =
        Trip.start(
            CUSTOMER,
            boat.id(),
            BoatType.STANDARD,
            Instant.EPOCH,
            RulesOfUse.DEFAULT.maxTripMinutes(),
            2);
    when(unlocks.unlock(CUSTOMER, "722692", 2)).thenReturn(new TripDetails(trip, boat));

    mockMvc.perform(unlock(unlockBody(" 722692 ", 2))).andExpect(status().isCreated());
  }

  @ParameterizedTest
  @ValueSource(strings = {"722-692", "72269", "7226921", "abcdef", ""})
  void aCodeThatIsNotSixDigitsIsRefusedWith400(String code) throws Exception {
    mockMvc.perform(unlock(unlockBody(code, 2))).andExpect(status().isBadRequest());

    verifyNoInteractions(unlocks);
  }

  @Test
  void aMissingCodeIsRefusedWith400() throws Exception {
    mockMvc.perform(unlock("{\"passengers\":2}")).andExpect(status().isBadRequest());

    verifyNoInteractions(unlocks);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"{\"unlockCode\":\"722692\",\"passengers\":0}", "{\"unlockCode\":\"722692\"}"})
  void unlockingWithoutPassengersIsRefusedWith400(String body) throws Exception {
    mockMvc.perform(unlock(body)).andExpect(status().isBadRequest());

    verifyNoInteractions(unlocks);
  }

  @Test
  void tooManyInvalidCodesIs429() throws Exception {
    unlockingThrows(new TooManyUnlockAttemptsException());

    mockMvc
        .perform(unlock(unlockBody("722692", 2)))
        .andExpect(status().isTooManyRequests())
        .andExpect(
            jsonPath("$.detail").value("Too many invalid codes. Try again in a few minutes."));
  }

  @Test
  void anUnknownCodeIs404() throws Exception {
    unlockingThrows(new UnknownUnlockCodeException());

    mockMvc.perform(unlock(unlockBody("722692", 2))).andExpect(status().isNotFound());
  }

  @Test
  void aBoatReservedByAnotherUserIs409() throws Exception {
    unlockingThrows(new BoatReservedException());

    mockMvc
        .perform(unlock(unlockBody("722692", 2)))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.detail").value("This boat is reserved by someone else."));
  }

  @Test
  void aCodeOfAnotherBoatThanTheReservedOneIs409() throws Exception {
    unlockingThrows(new NotTheReservedBoatException());

    mockMvc
        .perform(unlock(unlockBody("722692", 2)))
        .andExpect(status().isConflict())
        .andExpect(
            jsonPath("$.detail")
                .value("This code is not valid. Scan or type the code of the boat you reserved."));
  }

  @Test
  void aBoatThatIsNotAvailableIs409() throws Exception {
    unlockingThrows(new BoatNotBookableException());

    mockMvc.perform(unlock(unlockBody("722692", 2))).andExpect(status().isConflict());
  }

  @Test
  void aUserWhoAlreadyHasABoatIs409() throws Exception {
    unlockingThrows(new ActiveBoatExistsException());

    mockMvc.perform(unlock(unlockBody("722692", 2))).andExpect(status().isConflict());
  }

  @Test
  void aReservationThatJustExpiredIs409() throws Exception {
    unlockingThrows(new ReservationExpiredException(UUID.randomUUID()));

    mockMvc.perform(unlock(unlockBody("722692", 2))).andExpect(status().isConflict());
  }

  @Test
  void aReservationThatEndedMeanwhileIs409() throws Exception {
    unlockingThrows(new ReservationNotActiveException());

    mockMvc
        .perform(unlock(unlockBody("722692", 2)))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.detail").value("This reservation has already ended."));
  }

  @Test
  void aBoatTakenAtTheSameTimeIs409() throws Exception {
    unlockingThrows(new BoatTransitionRefusedException("T-01 was just taken by someone else."));

    mockMvc.perform(unlock(unlockBody("722692", 2))).andExpect(status().isConflict());
  }

  @Test
  void aBrokenRuleIs422WithTheRule() throws Exception {
    unlockingThrows(new UnlockRefusedException("BR4", "A STANDARD boat carries at most 5 people."));

    mockMvc
        .perform(unlock(unlockBody("722692", 2)))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.rule").value("BR4"))
        .andExpect(jsonPath("$.detail").value("A STANDARD boat carries at most 5 people."));
  }

  @Test
  @Requirement("BRK-55")
  void aDeclinedDepositIs422() throws Exception {
    unlockingThrows(new DepositDeclinedException("Your card declined the deposit."));

    mockMvc.perform(unlock(unlockBody("722692", 2))).andExpect(status().isUnprocessableContent());
  }

  @Test
  @Requirement("BRK-55")
  void aFailedPaymentGatewayIs502() throws Exception {
    unlockingThrows(new PaymentGatewayException("down", null));

    mockMvc
        .perform(unlock(unlockBody("722692", 2)))
        .andExpect(status().isBadGateway())
        .andExpect(jsonPath("$.detail").value("The payment could not be completed. Try again."));
  }

  @Test
  void aBoatThatRefusesTheUnlockIs409() throws Exception {
    unlockingThrows(new BoatCommandRejectedException("T-01", "unlock", "LOW_BATTERY"));

    mockMvc
        .perform(unlock(unlockBody("722692", 2)))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.reason").value("LOW_BATTERY"))
        .andExpect(
            jsonPath("$.detail").value("The boat did not carry out the command. Try again."));
  }

  @Test
  void aBoatThatDoesNotAnswerTheUnlockIs504() throws Exception {
    unlockingThrows(new BoatCommandTimeoutException("T-01", "unlock"));

    mockMvc
        .perform(unlock(unlockBody("722692", 2)))
        .andExpect(status().isGatewayTimeout())
        .andExpect(jsonPath("$.detail").value("The boat did not answer. Try again."));
  }

  // --- US-38: reporting a problem when ending the trip ---

  @Requirement("BRK-61")
  @Test
  void aReportedProblemReachesTheService() throws Exception {
    Boat boat = Boat.register("T-01", BoatType.STANDARD, UUID.randomUUID());
    Trip trip =
        Trip.start(
            CUSTOMER,
            boat.id(),
            BoatType.STANDARD,
            Instant.EPOCH,
            RulesOfUse.DEFAULT.maxTripMinutes(),
            1);
    when(trips.endCurrentTrip(CUSTOMER, BERTH, ProblemCategory.ENGINE, "Noisy"))
        .thenReturn(new TripDetails(trip, boat));

    mockMvc
        .perform(
            endTrip(
                "{\"berthId\":\"%s\",\"problem\":{\"category\":\"ENGINE\",\"note\":\"Noisy\"}}"
                    .formatted(BERTH)))
        .andExpect(status().isOk());

    verify(trips).endCurrentTrip(CUSTOMER, BERTH, ProblemCategory.ENGINE, "Noisy");
  }

  @Requirement("BRK-61")
  @ParameterizedTest
  @ValueSource(
      strings = {
        "{\"category\":\"engine\"}",
        "{\"category\":\"WHEEL\"}",
        "{\"note\":\"No category\"}"
      })
  void aProblemWithoutAKnownCategoryIsRefusedWith400(String problem) throws Exception {
    mockMvc
        .perform(endTrip("{\"berthId\":\"%s\",\"problem\":%s}".formatted(BERTH, problem)))
        .andExpect(status().isBadRequest());

    verifyNoInteractions(trips);
  }

  @Requirement("BRK-61")
  @Test
  void aNoteLongerThanAThousandCharactersIsRefusedWith400() throws Exception {
    String note = "x".repeat(BoatProblemReported.MAX_NOTE_LENGTH + 1);

    mockMvc
        .perform(
            endTrip(
                "{\"berthId\":\"%s\",\"problem\":{\"category\":\"HULL\",\"note\":\"%s\"}}"
                    .formatted(BERTH, note)))
        .andExpect(status().isBadRequest());

    verifyNoInteractions(trips);
  }

  /** A 12-minute STANDARD trip from Old Market to University, ended at 10:12. */
  private static PastTrip aPastTrip(String startDock, String endDock) {
    Trip trip =
        Trip.start(
            CUSTOMER,
            UUID.randomUUID(),
            BoatType.STANDARD,
            Instant.parse("2026-12-09T10:00:00Z"),
            RulesOfUse.DEFAULT.maxTripMinutes(),
            1);
    trip.end(BERTH, Instant.parse("2026-12-09T10:12:00Z"), TripPrice.NO_HOLD_FEE);
    return new PastTrip(trip, "T-01", startDock, endDock);
  }

  /** A STANDARD trip ended abandoned outside a dock, charged its 2000-cent recovery fee (BR15). */
  private static PastTrip anAbandonedPastTrip() {
    Trip trip =
        Trip.start(
            CUSTOMER,
            UUID.randomUUID(),
            BoatType.STANDARD,
            Instant.parse("2026-12-09T10:00:00Z"),
            RulesOfUse.DEFAULT.maxTripMinutes(),
            1);
    trip.trackPosition(new Position(40.640000, -8.650000), Instant.parse("2026-12-09T10:12:00Z"));
    trip.endAbandoned(null, TripPrice.NO_HOLD_FEE, 2000);
    return new PastTrip(trip, "T-01", "Old Market", "University");
  }

  @Test
  @Requirement("BRK-71")
  void listsThePastTripsOfTheUser() throws Exception {
    PastTrip past = aPastTrip("Old Market", "University");
    when(trips.pastTrips(CUSTOMER)).thenReturn(List.of(past));

    mockMvc
        .perform(get("/api/v1/trips").with(as(Role.END_USER, CUSTOMER)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value(past.trip().id().toString()))
        .andExpect(jsonPath("$[0].boatCode").value("T-01"))
        .andExpect(jsonPath("$[0].boatType").value("STANDARD"))
        .andExpect(jsonPath("$[0].startDock").value("Old Market"))
        .andExpect(jsonPath("$[0].endDock").value("University"))
        .andExpect(jsonPath("$[0].startedAt").value("2026-12-09T10:00:00Z"))
        .andExpect(jsonPath("$[0].endedAt").value("2026-12-09T10:12:00Z"))
        .andExpect(jsonPath("$[0].price.normalMinutes").value(12))
        .andExpect(jsonPath("$[0].price.recoveryFeeCents").value(0))
        .andExpect(jsonPath("$[0].price.totalCents").value(past.trip().priceCents()));
  }

  @Test
  @Requirement("BRK-71")
  void listsAnAbandonedTripWithItsRecoveryFee() throws Exception {
    PastTrip past = anAbandonedPastTrip();
    when(trips.pastTrips(CUSTOMER)).thenReturn(List.of(past));

    mockMvc
        .perform(get("/api/v1/trips").with(as(Role.END_USER, CUSTOMER)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].price.recoveryFeeCents").value(2000))
        .andExpect(jsonPath("$[0].price.totalCents").value(past.trip().priceCents()));
  }

  @Test
  @Requirement("BRK-71")
  void aTripWithAnUnknownStartDockHasNullStartDock() throws Exception {
    when(trips.pastTrips(CUSTOMER)).thenReturn(List.of(aPastTrip(null, "University")));

    mockMvc
        .perform(get("/api/v1/trips").with(as(Role.END_USER, CUSTOMER)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].startDock").value(nullValue()))
        .andExpect(jsonPath("$[0].endDock").value("University"));
  }

  @Test
  @Requirement("BRK-71")
  void aUserWithoutTripsGetsAnEmptyList() throws Exception {
    when(trips.pastTrips(CUSTOMER)).thenReturn(List.of());

    mockMvc
        .perform(get("/api/v1/trips").with(as(Role.END_USER, CUSTOMER)))
        .andExpect(status().isOk())
        .andExpect(content().json("[]"));
  }
}
