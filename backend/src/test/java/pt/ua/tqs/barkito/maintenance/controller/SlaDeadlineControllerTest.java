package pt.ua.tqs.barkito.maintenance.controller;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static pt.ua.tqs.barkito.accounts.adapter.security.TestRoles.as;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import pt.ua.tqs.barkito.accounts.adapter.security.SecuredWebMvcTestConfig;
import pt.ua.tqs.barkito.accounts.models.Role;
import pt.ua.tqs.barkito.maintenance.application.SlaService;
import pt.ua.tqs.barkito.maintenance.models.SlaDeadlines;
import pt.ua.tqs.barkito.maintenance.models.TicketType;

/** US-28: the client manager reads and changes the SLA deadlines, in minutes. */
@Requirement("BRK-70")
@WebMvcTest(SlaDeadlineController.class)
@Import(SecuredWebMvcTestConfig.class)
class SlaDeadlineControllerTest {

  @Autowired private MockMvc mockMvc;

  @MockitoBean private SlaService slaService;

  @Test
  void theDeadlinesInForceAreInMinutes() throws Exception {
    when(slaService.current()).thenReturn(SlaDeadlines.DEFAULT);

    mockMvc
        .perform(get("/api/v1/sla-deadlines").with(as(Role.CLIENT_MANAGER)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.deadlineMinutes.TOW").value(120))
        .andExpect(jsonPath("$.deadlineMinutes.REPAIR").value(1440));
  }

  @Test
  void changingTheDeadlinesReturnsThoseNowInForce() throws Exception {
    SlaDeadlines changed =
        SlaDeadlines.ofMinutes(
            Map.of(
                TicketType.TOW,
                90,
                TicketType.CHARGE,
                60,
                TicketType.RETURN,
                240,
                TicketType.REPAIR,
                720));
    when(slaService.change(changed)).thenReturn(changed);

    mockMvc
        .perform(
            put("/api/v1/sla-deadlines")
                .with(as(Role.CLIENT_MANAGER))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"deadlineMinutes": {"TOW": 90, "CHARGE": 60, "RETURN": 240, "REPAIR": 720}}
                    """))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.deadlineMinutes.REPAIR").value(720));
  }

  @Test
  void aTowDeadlineOf30MinutesIs422AndChangesNothing() throws Exception {
    mockMvc
        .perform(
            put("/api/v1/sla-deadlines")
                .with(as(Role.CLIENT_MANAGER))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"deadlineMinutes": {"TOW": 30, "CHARGE": 120, "RETURN": 240, "REPAIR": 1440}}
                    """))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.detail").value(containsString("TOW")));

    verify(slaService, never()).change(any());
  }
}
