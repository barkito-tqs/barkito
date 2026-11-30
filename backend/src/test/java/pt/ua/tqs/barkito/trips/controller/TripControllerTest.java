package pt.ua.tqs.barkito.trips.controller;

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import pt.ua.tqs.barkito.accounts.adapter.security.SecuredWebMvcTestConfig;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.trips.application.TripService;

/** Answers the Cucumber scenarios cannot provoke on demand (US-13). */
@WebMvcTest(TripController.class)
@Import(SecuredWebMvcTestConfig.class)
class TripControllerTest {

  private static final String CUSTOMER = "user-42";

  @Autowired private MockMvc mockMvc;

  @MockitoBean private TripService trips;

  /**
   * A telemetry reading changed the boat while its trip was ending, so nothing was ended; the user
   * is told to try again instead of getting a 500.
   */
  @Test
  void aBoatChangedWhileItsTripEndsIsAConflictToRetry() throws Exception {
    when(trips.endCurrentTrip(CUSTOMER))
        .thenThrow(new ObjectOptimisticLockingFailureException(Boat.class, "boat-id"));

    mockMvc
        .perform(
            post("/api/v1/trips/current/end")
                .with(
                    jwt()
                        .jwt(token -> token.subject(CUSTOMER))
                        .authorities(new SimpleGrantedAuthority("ROLE_END_USER"))))
        .andExpect(status().isConflict())
        .andExpect(
            jsonPath("$.detail").value("The boat changed while the trip was ending. Try again."));
  }
}
