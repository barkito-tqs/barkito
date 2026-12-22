package pt.ua.tqs.barkito.accounts.adapter.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static pt.ua.tqs.barkito.accounts.adapter.security.TestRoles.as;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.RequestDispatcher;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import pt.ua.tqs.barkito.accounts.application.CustomerService;
import pt.ua.tqs.barkito.accounts.models.Role;
import pt.ua.tqs.barkito.fleet.application.AvailableBoatService;
import pt.ua.tqs.barkito.fleet.application.BerthLimitService;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.application.DockService;
import pt.ua.tqs.barkito.fleet.controller.AvailableBoatController;
import pt.ua.tqs.barkito.fleet.controller.BerthLimitController;
import pt.ua.tqs.barkito.fleet.controller.BoatController;
import pt.ua.tqs.barkito.fleet.controller.DockController;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.gbfs.application.GbfsFeedService;
import pt.ua.tqs.barkito.gbfs.controller.GbfsController;
import pt.ua.tqs.barkito.maintenance.application.FieldTechnicianService;
import pt.ua.tqs.barkito.maintenance.application.SlaService;
import pt.ua.tqs.barkito.maintenance.application.TicketDetails;
import pt.ua.tqs.barkito.maintenance.application.TicketService;
import pt.ua.tqs.barkito.maintenance.controller.FieldTechnicianController;
import pt.ua.tqs.barkito.maintenance.controller.SlaDeadlineController;
import pt.ua.tqs.barkito.maintenance.controller.TechnicianTicketController;
import pt.ua.tqs.barkito.maintenance.controller.TicketController;
import pt.ua.tqs.barkito.maintenance.models.SlaDeadlines;
import pt.ua.tqs.barkito.maintenance.models.Ticket;
import pt.ua.tqs.barkito.maintenance.models.TicketStatus;
import pt.ua.tqs.barkito.maintenance.models.TicketType;
import pt.ua.tqs.barkito.payments.application.PaymentMethodService;
import pt.ua.tqs.barkito.payments.controller.PaymentMethodController;
import pt.ua.tqs.barkito.payments.models.CardSetup;
import pt.ua.tqs.barkito.payments.models.CardSummary;
import pt.ua.tqs.barkito.payments.models.SetupMode;
import pt.ua.tqs.barkito.reporting.application.KpiService;
import pt.ua.tqs.barkito.reporting.application.TechnicalMetricsService;
import pt.ua.tqs.barkito.reporting.controller.KpiController;
import pt.ua.tqs.barkito.reporting.controller.TechnicalMetricsController;
import pt.ua.tqs.barkito.reporting.models.KpiPeriod;
import pt.ua.tqs.barkito.reporting.models.KpiSummary;
import pt.ua.tqs.barkito.reporting.models.MetricsWindow;
import pt.ua.tqs.barkito.reporting.models.ServiceKpis;
import pt.ua.tqs.barkito.reporting.models.TechnicalMetric;
import pt.ua.tqs.barkito.reporting.models.TechnicalMetrics;
import pt.ua.tqs.barkito.rules.application.RulesService;
import pt.ua.tqs.barkito.rules.controller.RulesOfUseController;
import pt.ua.tqs.barkito.rules.models.RulesOfUse;
import pt.ua.tqs.barkito.trips.application.ReservationService;
import pt.ua.tqs.barkito.trips.application.TripDetails;
import pt.ua.tqs.barkito.trips.application.TripService;
import pt.ua.tqs.barkito.trips.application.UnlockService;
import pt.ua.tqs.barkito.trips.controller.ReservationController;
import pt.ua.tqs.barkito.trips.controller.TripController;
import pt.ua.tqs.barkito.trips.models.Reservation;
import pt.ua.tqs.barkito.trips.models.Trip;

/**
 * The authorization matrix (US-02): every endpoint lets in only its role. Add a row to {@link
 * #ENDPOINTS} for every new endpoint.
 */
@WebMvcTest({
  BoatController.class,
  GbfsController.class,
  AvailableBoatController.class,
  DockController.class,
  TicketController.class,
  PaymentMethodController.class,
  TechnicianTicketController.class,
  FieldTechnicianController.class,
  ReservationController.class,
  TripController.class,
  RulesOfUseController.class,
  SlaDeadlineController.class,
  BerthLimitController.class,
  KpiController.class,
  TechnicalMetricsController.class
})
@Import(SecuredWebMvcTestConfig.class)
@Requirement("BRK-41")
class EndpointAuthorizationTest {

  private static final UUID ID = UUID.fromString("7c9e6679-7425-40de-944b-e07fc1f90ae7");

  private static final Endpoint[] ENDPOINTS = {
    new Endpoint(HttpMethod.GET, "/api/v1/boats", Role.OPERATOR),
    new Endpoint(HttpMethod.POST, "/api/v1/boats", Role.OPERATOR),
    new Endpoint(HttpMethod.GET, "/api/v1/boats/" + ID, Role.OPERATOR),
    new Endpoint(HttpMethod.POST, "/api/v1/boats/" + ID + "/activation", Role.OPERATOR),
    new Endpoint(HttpMethod.POST, "/api/v1/boats/" + ID + "/deactivation", Role.OPERATOR),
    new Endpoint(HttpMethod.POST, "/api/v1/boats/" + ID + "/retirement", Role.OPERATOR),
    new Endpoint(HttpMethod.GET, "/api/v1/docks/" + ID + "/boats", Role.END_USER),
    new Endpoint(HttpMethod.GET, "/api/v1/docks/free-berths", Role.END_USER),
    new Endpoint(HttpMethod.GET, "/api/v1/docks", Role.OPERATOR),
    new Endpoint(HttpMethod.POST, "/api/v1/docks", Role.OPERATOR),
    new Endpoint(HttpMethod.GET, "/api/v1/docks/" + ID, Role.OPERATOR),
    new Endpoint(
        HttpMethod.GET,
        "/api/v1/docks/" + ID + "/free-berths",
        Set.of(Role.OPERATOR, Role.TECHNICIAN)),
    new Endpoint(HttpMethod.POST, "/api/v1/docks/" + ID + "/berths", Role.OPERATOR),
    new Endpoint(HttpMethod.GET, "/api/v1/tickets", Role.OPERATOR),
    new Endpoint(
        HttpMethod.PUT, "/api/v1/docks/" + ID + "/berths/" + ID + "/service", Role.OPERATOR),
    new Endpoint(HttpMethod.PUT, "/api/v1/tickets/" + ID + "/technician", Role.OPERATOR),
    new Endpoint(HttpMethod.POST, "/api/v1/payment-method/setup-intent", Role.END_USER),
    new Endpoint(HttpMethod.PUT, "/api/v1/payment-method", Role.END_USER),
    new Endpoint(HttpMethod.GET, "/api/v1/payment-method", Role.END_USER),
    new Endpoint(HttpMethod.DELETE, "/api/v1/payment-method", Role.END_USER),
    new Endpoint(HttpMethod.POST, "/api/v1/reservations", Role.END_USER),
    new Endpoint(HttpMethod.GET, "/api/v1/reservations/current", Role.END_USER),
    new Endpoint(HttpMethod.GET, "/api/v1/reservations/latest", Role.END_USER),
    new Endpoint(HttpMethod.POST, "/api/v1/reservations/" + ID + "/cancel", Role.END_USER),
    new Endpoint(HttpMethod.GET, "/api/v1/trips", Role.END_USER),
    new Endpoint(HttpMethod.GET, "/api/v1/trips/current", Role.END_USER),
    new Endpoint(HttpMethod.POST, "/api/v1/trips/current/end", Role.END_USER),
    new Endpoint(HttpMethod.POST, "/api/v1/trips", Role.END_USER),
    new Endpoint(HttpMethod.GET, "/api/v1/technicians", Role.OPERATOR),
    new Endpoint(HttpMethod.PUT, "/api/v1/technicians/" + ID + "/dock", Role.OPERATOR),
    new Endpoint(HttpMethod.GET, "/api/v1/technician/tickets", Role.TECHNICIAN),
    new Endpoint(HttpMethod.POST, "/api/v1/technician/tickets/" + ID + "/notes", Role.TECHNICIAN),
    new Endpoint(HttpMethod.POST, "/api/v1/technician/tickets/" + ID + "/closure", Role.TECHNICIAN),
    new Endpoint(HttpMethod.POST, "/api/v1/technician/tickets/" + ID + "/arrival", Role.TECHNICIAN),
    new Endpoint(HttpMethod.GET, "/api/v1/rules-of-use", Role.CLIENT_MANAGER),
    new Endpoint(HttpMethod.PUT, "/api/v1/rules-of-use", Role.CLIENT_MANAGER),
    new Endpoint(HttpMethod.GET, "/api/v1/sla-deadlines", Role.CLIENT_MANAGER),
    new Endpoint(HttpMethod.PUT, "/api/v1/sla-deadlines", Role.CLIENT_MANAGER),
    new Endpoint(HttpMethod.GET, "/api/v1/kpis?from=2026-11-01&to=2026-11-30", Role.CLIENT_MANAGER),
    new Endpoint(HttpMethod.GET, "/api/v1/technical-metrics?window=24h", Role.CLIENT_MANAGER),
    new Endpoint(HttpMethod.GET, "/api/v1/docks/berth-limits", Role.CLIENT_MANAGER),
    new Endpoint(HttpMethod.PUT, "/api/v1/docks/" + ID + "/berth-limit", Role.CLIENT_MANAGER),
  };

  @Autowired private MockMvc mockMvc;

  @MockitoBean private BoatService boatService;

  @MockitoBean private AvailableBoatService availableBoatService;

  @MockitoBean private DockService dockService;

  @MockitoBean private BerthLimitService berthLimitService;

  @MockitoBean private TicketService ticketService;

  @MockitoBean private FieldTechnicianService fieldTechnicianService;

  @MockitoBean private PaymentMethodService paymentMethodService;
  @MockitoBean private ReservationService reservationService;

  @MockitoBean private TripService tripService;

  @MockitoBean private UnlockService unlockService;

  @MockitoBean private CustomerService customerService;

  @MockitoBean private RulesService rulesService;

  @MockitoBean private SlaService slaService;

  @MockitoBean private GbfsFeedService gbfsFeedService;

  @MockitoBean private KpiService kpiService;

  @MockitoBean private TechnicalMetricsService technicalMetricsService;

  private record Endpoint(HttpMethod method, String path, Set<Role> allowed) {

    Endpoint(HttpMethod method, String path, Role allowed) {
      this(method, path, Set.of(allowed));
    }

    MockHttpServletRequestBuilder toRequest() {
      MockHttpServletRequestBuilder builder = request(method, path);
      return method == HttpMethod.POST || method == HttpMethod.PUT
          ? builder.contentType(MediaType.APPLICATION_JSON).content("{}")
          : builder;
    }
  }

  static Stream<Endpoint> everyEndpoint() {
    return Arrays.stream(ENDPOINTS);
  }

  static Stream<Arguments> everyEndpointWithEveryRole() {
    return everyEndpoint()
        .flatMap(endpoint -> Arrays.stream(Role.values()).map(r -> Arguments.of(endpoint, r)));
  }

  /** The services answer with a boat, so an allowed request reaches a real response. */
  @BeforeEach
  void servicesAnswer() {
    Boat boat = Boat.register("B-16", BoatType.XL, ID);
    when(boatService.activate(any(), any())).thenReturn(boat);
    when(boatService.deactivate(any())).thenReturn(boat);
    when(paymentMethodService.startCardSetup(any()))
        .thenReturn(new CardSetup("seti_1", "seti_1_secret", SetupMode.FAKE));
    when(paymentMethodService.save(any(), any()))
        .thenReturn(new CardSummary("visa", "4242", 12, 2034));
    Ticket ticket =
        new Ticket(
            ID,
            ID,
            TicketType.CHARGE,
            TicketStatus.CLOSED,
            ID,
            Instant.EPOCH,
            Instant.EPOCH,
            null,
            Instant.EPOCH);
    TicketDetails details = new TicketDetails(ticket, "B-16", "Tiago Ferreira", List.of());
    when(ticketService.close(any(), any(), any())).thenReturn(details);
    when(ticketService.recordArrival(any(), any())).thenReturn(details);
    Reservation cancelled = Reservation.start("user", ID, BoatType.XL, Instant.EPOCH);
    cancelled.cancel(Instant.EPOCH);
    when(reservationService.cancel(any(), any())).thenReturn(cancelled);
    Trip trip =
        Trip.start("user", ID, BoatType.XL, Instant.EPOCH, RulesOfUse.DEFAULT.maxTripMinutes(), 1);
    when(tripService.endCurrentTrip(any(), any(), any(), any()))
        .thenReturn(new TripDetails(trip, boat));
    when(rulesService.current()).thenReturn(RulesOfUse.DEFAULT);
    when(slaService.current()).thenReturn(SlaDeadlines.DEFAULT);
    when(gbfsFeedService.now()).thenReturn(Instant.EPOCH);
    KpiPeriod november = new KpiPeriod(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30));
    when(kpiService.kpis(any(), any()))
        .thenReturn(
            new ServiceKpis(
                new KpiSummary(november, 0, 0, null, 0, 0, null, 0, null),
                List.of(),
                List.of(),
                0,
                0));
    when(technicalMetricsService.metrics(any()))
        .thenReturn(
            new TechnicalMetrics(
                MetricsWindow.LAST_DAY,
                new TechnicalMetric(null, null),
                new TechnicalMetric(null, null),
                new TechnicalMetric(null, null),
                new TechnicalMetric(null, null),
                new TechnicalMetric(null, null),
                new TechnicalMetric(null, null)));
  }

  @ParameterizedTest
  @MethodSource("everyEndpointWithEveryRole")
  void eachEndpointLetsInOnlyItsRole(Endpoint endpoint, Role role) throws Exception {
    int status =
        mockMvc.perform(endpoint.toRequest().with(as(role))).andReturn().getResponse().getStatus();

    if (endpoint.allowed().contains(role)) {
      assertThat(status)
          .isNotIn(HttpStatus.UNAUTHORIZED.value(), HttpStatus.FORBIDDEN.value())
          .isLessThan(HttpStatus.INTERNAL_SERVER_ERROR.value());
    } else {
      assertThat(status).isEqualTo(HttpStatus.FORBIDDEN.value());
    }
  }

  @ParameterizedTest
  @MethodSource("everyEndpoint")
  void aRequestWithoutATokenIsRefusedWith401(Endpoint endpoint) throws Exception {
    mockMvc.perform(endpoint.toRequest()).andExpect(status().isUnauthorized());
  }

  @ParameterizedTest
  @MethodSource("everyEndpoint")
  void aTokenTheDecoderRejectsIsRefusedWith401(Endpoint endpoint) throws Exception {
    mockMvc
        .perform(endpoint.toRequest().header(HttpHeaders.AUTHORIZATION, "Bearer banana"))
        .andExpect(status().isUnauthorized());
  }

  /**
   * US-24: the WebSocket handshake is open, because a browser cannot send a header with it; the
   * STOMP CONNECT frame then carries the token (StompSecurityConfig). Not in {@link #ENDPOINTS},
   * whose rows need a role.
   */
  @Test
  void theWebSocketHandshakeNeedsNoToken() throws Exception {
    int status = mockMvc.perform(get("/api/v1/ws")).andReturn().getResponse().getStatus();

    assertThat(status).isNotIn(HttpStatus.UNAUTHORIZED.value(), HttpStatus.FORBIDDEN.value());
  }

  /** US-37: the GBFS feed is open data, so it is the one part of the API that needs no token. */
  @Test
  void theGbfsFeedNeedsNoToken() throws Exception {
    int status =
        mockMvc.perform(get("/api/v1/gbfs/gbfs.json")).andReturn().getResponse().getStatus();

    assertThat(status).isEqualTo(HttpStatus.OK.value());
  }

  @Test
  void anEndpointWithoutARuleIsRefused() throws Exception {
    mockMvc.perform(get("/api/v1/unmapped").with(as(Role.ADMIN))).andExpect(status().isForbidden());
    mockMvc.perform(get("/api/v1/unmapped")).andExpect(status().isUnauthorized());
  }

  /** A 400 or 404 of an allowed request is forwarded to /error, which must not turn it into 401. */
  @Test
  void theErrorDispatchIsNotRefused() throws Exception {
    int status =
        mockMvc
            .perform(
                get("/error")
                    .requestAttr(RequestDispatcher.ERROR_STATUS_CODE, HttpStatus.NOT_FOUND.value())
                    .with(
                        request -> {
                          request.setDispatcherType(DispatcherType.ERROR);
                          return request;
                        }))
            .andReturn()
            .getResponse()
            .getStatus();

    assertThat(status).isNotIn(HttpStatus.UNAUTHORIZED.value(), HttpStatus.FORBIDDEN.value());
  }
}
