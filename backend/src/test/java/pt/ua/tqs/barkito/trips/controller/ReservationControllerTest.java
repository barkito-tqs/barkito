package pt.ua.tqs.barkito.trips.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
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
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import pt.ua.tqs.barkito.accounts.adapter.security.SecuredWebMvcTestConfig;
import pt.ua.tqs.barkito.fleet.application.BoatNotFoundException;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.application.DockService;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatTransitionRefusedException;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.trips.application.ActiveBoatExistsException;
import pt.ua.tqs.barkito.trips.application.BoatNotBookableException;
import pt.ua.tqs.barkito.trips.application.ReservationNotActiveException;
import pt.ua.tqs.barkito.trips.application.ReservationNotFoundException;
import pt.ua.tqs.barkito.trips.application.ReservationPendingException;
import pt.ua.tqs.barkito.trips.application.ReservationRefusedException;
import pt.ua.tqs.barkito.trips.application.ReservationService;
import pt.ua.tqs.barkito.trips.models.Reservation;

@WebMvcTest(ReservationController.class)
@Import(SecuredWebMvcTestConfig.class)
class ReservationControllerTest {

  private static final String URL = "/api/v1/reservations";
  private static final String CUSTOMER = "user-42";
  private static final UUID BOAT = UUID.fromString("7c9e6679-7425-40de-944b-e07fc1f90ae7");
  private static final UUID BERTH = UUID.fromString("b0000000-0000-4000-8000-000000000001");
  private static final UUID DOCK = UUID.fromString("d0c0a000-0000-4000-8000-000000000001");
  private static final Instant TEN_O_CLOCK = Instant.parse("2026-11-29T10:00:00Z");

  @Autowired private MockMvc mockMvc;

  @MockitoBean private ReservationService reservations;

  @MockitoBean private BoatService boats;

  @MockitoBean private DockService docks;

  /** An end user whose token has the subject {@link #CUSTOMER}. */
  private static RequestPostProcessor endUser() {
    return jwt()
        .jwt(token -> token.subject(CUSTOMER))
        .authorities(new SimpleGrantedAuthority("ROLE_END_USER"));
  }

  private static String body(String boatId) {
    return "{\"boatId\": %s}".formatted(boatId);
  }

  private void theBoatIsR01() {
    BoatStatus reading = new BoatStatus(80, BERTH, null, true, false, List.of());
    when(docks.findDockOfBerth(BERTH)).thenReturn(Optional.of(DOCK));
    when(boats.findById(BOAT))
        .thenReturn(
            Optional.of(
                Boat.restore(
                    BOAT,
                    "R-01",
                    BoatType.STANDARD,
                    UUID.randomUUID(),
                    BoatState.RESERVED,
                    reading)));
  }

  @Test
  void reservesTheBoatForTheTokenSubject() throws Exception {
    theBoatIsR01();
    when(reservations.reserve(CUSTOMER, BOAT))
        .thenReturn(Reservation.start(CUSTOMER, BOAT, BoatType.STANDARD, TEN_O_CLOCK));

    mockMvc
        .perform(
            post(URL)
                .with(endUser())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body("\"" + BOAT + "\"")))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.boatId").value(BOAT.toString()))
        .andExpect(jsonPath("$.boatCode").value("R-01"))
        .andExpect(jsonPath("$.boatType").value("STANDARD"))
        .andExpect(jsonPath("$.dockId").value(DOCK.toString()))
        .andExpect(jsonPath("$.status").value("ACTIVE"))
        .andExpect(jsonPath("$.startedAt").value("2026-11-29T10:00:00Z"))
        .andExpect(jsonPath("$.expiresAt").value("2026-11-29T10:15:00Z"));
  }

  @Test
  void aMissingBoatIdIsABadRequest() throws Exception {
    mockMvc
        .perform(post(URL).with(endUser()).contentType(MediaType.APPLICATION_JSON).content("{}"))
        .andExpect(status().isBadRequest());
    verifyNoInteractions(reservations);
  }

  @Test
  void aBoatIdThatIsNotAUuidIsABadRequest() throws Exception {
    mockMvc
        .perform(
            post(URL)
                .with(endUser())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body("\"banana\"")))
        .andExpect(status().isBadRequest());
    verifyNoInteractions(reservations);
  }

  @Test
  void anUnknownBoatIsNotFound() throws Exception {
    when(reservations.reserve(eq(CUSTOMER), any())).thenThrow(new BoatNotFoundException(BOAT));

    reserve().andExpect(status().isNotFound());
  }

  @Test
  void aBoatThatIsNotBookableIsAConflict() throws Exception {
    when(reservations.reserve(eq(CUSTOMER), any())).thenThrow(new BoatNotBookableException("R-01"));

    reserve()
        .andExpect(status().isConflict())
        .andExpect(
            jsonPath("$.detail").value("R-01 is not available to reserve; pick another boat."));
  }

  @Test
  void aReservationThatLostTheRaceIsAConflict() throws Exception {
    when(reservations.reserve(eq(CUSTOMER), any()))
        .thenThrow(new BoatTransitionRefusedException("R-01 is not available to reserve."));

    reserve().andExpect(status().isConflict());
  }

  @Test
  void aUserWithAnActiveBoatIsAConflict() throws Exception {
    when(reservations.reserve(eq(CUSTOMER), any())).thenThrow(new ActiveBoatExistsException());

    reserve().andExpect(status().isConflict());
  }

  @Test
  void aBrokenRuleIsUnprocessableWithTheRuleAndAReadableDetail() throws Exception {
    when(reservations.reserve(eq(CUSTOMER), any()))
        .thenThrow(new ReservationRefusedException("BR2", "Settle your debt first."));

    reserve()
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.rule").value("BR2"))
        .andExpect(jsonPath("$.detail").value("Settle your debt first."));
  }

  @Test
  void theCurrentReservationIsShown() throws Exception {
    theBoatIsR01();
    when(reservations.current(CUSTOMER))
        .thenReturn(Optional.of(Reservation.start(CUSTOMER, BOAT, BoatType.STANDARD, TEN_O_CLOCK)));

    mockMvc
        .perform(get(URL + "/current").with(endUser()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.boatCode").value("R-01"))
        .andExpect(jsonPath("$.expiresAt").value("2026-11-29T10:15:00Z"));
  }

  @Test
  void withoutAnActiveReservationTheCurrentOneIsNotFound() throws Exception {
    when(reservations.current(CUSTOMER)).thenReturn(Optional.empty());

    mockMvc.perform(get(URL + "/current").with(endUser())).andExpect(status().isNotFound());
  }

  private static Reservation reservedAtTen() {
    return Reservation.start(CUSTOMER, BOAT, BoatType.STANDARD, TEN_O_CLOCK);
  }

  @Test
  void cancellingReturnsTheEndedReservationWithItsFee() throws Exception {
    theBoatIsR01();
    Reservation cancelled = reservedAtTen().cancel(TEN_O_CLOCK.plusSeconds(260));
    when(reservations.cancel(CUSTOMER, cancelled.id())).thenReturn(cancelled);

    mockMvc
        .perform(post(URL + "/" + cancelled.id() + "/cancel").with(endUser()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("CANCELLED"))
        .andExpect(jsonPath("$.endReason").value("CANCELLED_BY_USER"))
        .andExpect(jsonPath("$.holdFeeCents").value(125))
        .andExpect(jsonPath("$.endedAt").value("2026-11-29T10:04:20Z"));
  }

  @Test
  void cancellingAReservationThatIsNotTheUsersIsNotFound() throws Exception {
    UUID id = UUID.randomUUID();
    when(reservations.cancel(CUSTOMER, id)).thenThrow(new ReservationNotFoundException(id));

    mockMvc
        .perform(post(URL + "/" + id + "/cancel").with(endUser()))
        .andExpect(status().isNotFound());
  }

  @Test
  void cancellingAnEndedReservationIsAConflict() throws Exception {
    UUID id = UUID.randomUUID();
    when(reservations.cancel(CUSTOMER, id)).thenThrow(new ReservationNotActiveException());

    mockMvc
        .perform(post(URL + "/" + id + "/cancel").with(endUser()))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.detail").value("This reservation has already ended."));
  }

  @Test
  void cancellingAReservationStillBeingMadeIsAConflict() throws Exception {
    UUID id = UUID.randomUUID();
    when(reservations.cancel(CUSTOMER, id)).thenThrow(new ReservationPendingException());

    mockMvc
        .perform(post(URL + "/" + id + "/cancel").with(endUser()))
        .andExpect(status().isConflict());
  }

  @Test
  void theLatestReservationIsShownEvenWhenItExpired() throws Exception {
    theBoatIsR01();
    when(reservations.latest(CUSTOMER)).thenReturn(Optional.of(reservedAtTen().expire()));

    mockMvc
        .perform(get(URL + "/latest").with(endUser()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("EXPIRED"))
        .andExpect(jsonPath("$.endReason").value("EXPIRED"))
        .andExpect(jsonPath("$.holdFeeCents").value(375));
  }

  @Test
  void withNoReservationsTheLatestOneIsNotFound() throws Exception {
    when(reservations.latest(CUSTOMER)).thenReturn(Optional.empty());

    mockMvc.perform(get(URL + "/latest").with(endUser())).andExpect(status().isNotFound());
  }

  private org.springframework.test.web.servlet.ResultActions reserve() throws Exception {
    return mockMvc.perform(
        post(URL)
            .with(endUser())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body("\"" + BOAT + "\"")));
  }
}
