package pt.ua.tqs.barkito.trips.controller;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import pt.ua.tqs.barkito.accounts.adapter.security.SecuredWebMvcTestConfig;
import pt.ua.tqs.barkito.fleet.application.DockService;
import pt.ua.tqs.barkito.fleet.models.Berth;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.trips.application.TripDetails;
import pt.ua.tqs.barkito.trips.application.TripService;
import pt.ua.tqs.barkito.trips.models.Trip;
import pt.ua.tqs.barkito.trips.models.TripRules;
import pt.ua.tqs.barkito.trips.port.BoatCommandRejectedException;
import pt.ua.tqs.barkito.trips.port.BoatCommandTimeoutException;

/** Answers the Cucumber scenarios cannot provoke on demand (US-13). */
@WebMvcTest(TripController.class)
@Import(SecuredWebMvcTestConfig.class)
class TripControllerTest {

  private static final String CUSTOMER = "user-42";

  private static final UUID BERTH = UUID.fromString("0f8fad5b-d9cb-469f-a165-70867728950e");

  @Autowired private MockMvc mockMvc;

  @MockitoBean private TripService trips;

  @MockitoBean private DockService docks;

  /**
   * A telemetry reading changed the boat while its trip was ending, so nothing was ended; the user
   * is told to try again instead of getting a 500.
   */
  @Test
  void aBoatChangedWhileItsTripEndsIsAConflictToRetry() throws Exception {
    when(trips.endCurrentTrip(CUSTOMER, BERTH))
        .thenThrow(new ObjectOptimisticLockingFailureException(Boat.class, "boat-id"));

    mockMvc
        .perform(endTrip("{\"berthId\":\"%s\"}".formatted(BERTH)))
        .andExpect(status().isConflict())
        .andExpect(
            jsonPath("$.detail").value("The boat changed while the trip was ending. Try again."));
  }

  /** The boat refused the lock, so the trip did not end. */
  @Test
  void aBoatThatRefusesTheLockIsAConflict() throws Exception {
    when(trips.endCurrentTrip(CUSTOMER, BERTH))
        .thenThrow(new BoatCommandRejectedException("T-01", "lock", "NOT_AT_HUB"));

    mockMvc
        .perform(endTrip("{\"berthId\":\"%s\"}".formatted(BERTH)))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.reason").value("NOT_AT_HUB"));
  }

  /** The boat did not answer the lock, so the trip did not end and the user can try again. */
  @Test
  void aBoatThatDoesNotAnswerTheLockIsAGatewayTimeout() throws Exception {
    when(trips.endCurrentTrip(CUSTOMER, BERTH))
        .thenThrow(new BoatCommandTimeoutException("T-01", "lock"));

    mockMvc
        .perform(endTrip("{\"berthId\":\"%s\"}".formatted(BERTH)))
        .andExpect(status().isGatewayTimeout())
        .andExpect(
            jsonPath("$.detail").value("The boat did not answer. Try ending the trip again."));
  }

  /** BR14: the end user chooses the berth the trip ends in. */
  @Test
  void theTripEndsInTheBerthTheUserChose() throws Exception {
    Boat boat = Boat.register("T-01", BoatType.STANDARD, UUID.randomUUID());
    Trip trip =
        Trip.start(
            CUSTOMER,
            boat.id(),
            BoatType.STANDARD,
            Instant.EPOCH,
            TripRules.DEFAULT.maxMinutes(),
            1);
    when(trips.endCurrentTrip(CUSTOMER, BERTH)).thenReturn(new TripDetails(trip, boat));

    mockMvc.perform(endTrip("{\"berthId\":\"%s\"}".formatted(BERTH))).andExpect(status().isOk());

    verify(trips).endCurrentTrip(CUSTOMER, BERTH);
  }

  /** BR4: the trip shows how many people are on board. */
  @Test
  void theTripShowsItsPassengers() throws Exception {
    Boat boat = Boat.register("T-01", BoatType.STANDARD, UUID.randomUUID());
    Trip trip =
        Trip.start(
            CUSTOMER,
            boat.id(),
            BoatType.STANDARD,
            Instant.EPOCH,
            TripRules.DEFAULT.maxMinutes(),
            4);
    when(trips.endCurrentTrip(CUSTOMER, BERTH)).thenReturn(new TripDetails(trip, boat));

    mockMvc
        .perform(endTrip("{\"berthId\":\"%s\"}".formatted(BERTH)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.passengers").value(4))
        .andExpect(jsonPath("$.unlockCode").doesNotExist());
  }

  @Test
  void endingATripWithoutABerthIsRefusedWith400() throws Exception {
    mockMvc.perform(endTrip("{}")).andExpect(status().isBadRequest());

    verifyNoInteractions(trips);
  }

  private static MockHttpServletRequestBuilder endTrip(String body) {
    return post("/api/v1/trips/current/end")
        .contentType(MediaType.APPLICATION_JSON)
        .content(body)
        .with(
            jwt()
                .jwt(token -> token.subject(CUSTOMER))
                .authorities(new SimpleGrantedAuthority("ROLE_END_USER")));
  }

  /**
   * BR14: the trip in progress shows the dock the boat is at and its free berths to choose from.
   */
  @Test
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
            TripRules.DEFAULT.maxMinutes(),
            1);
    when(trips.currentTrip(CUSTOMER)).thenReturn(Optional.of(new TripDetails(trip, boat)));
    when(docks.freeBerthsAt(dock)).thenReturn(List.of(new Berth(BERTH, dock, 2, true)));

    mockMvc
        .perform(
            get("/api/v1/trips/current")
                .with(
                    jwt()
                        .jwt(token -> token.subject(CUSTOMER))
                        .authorities(new SimpleGrantedAuthority("ROLE_END_USER"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.dockId").value(dock.toString()))
        .andExpect(jsonPath("$.freeBerths[0].id").value(BERTH.toString()))
        .andExpect(jsonPath("$.freeBerths[0].number").value(2));
  }

  @Test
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
            TripRules.DEFAULT.maxMinutes(),
            1);
    when(trips.currentTrip(CUSTOMER)).thenReturn(Optional.of(new TripDetails(trip, boat)));

    mockMvc
        .perform(
            get("/api/v1/trips/current")
                .with(
                    jwt()
                        .jwt(token -> token.subject(CUSTOMER))
                        .authorities(new SimpleGrantedAuthority("ROLE_END_USER"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.dockId").doesNotExist())
        .andExpect(jsonPath("$.freeBerths").isEmpty());
  }
}
