package pt.ua.tqs.barkito.maintenance.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static pt.ua.tqs.barkito.accounts.adapter.security.TestRoles.as;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import pt.ua.tqs.barkito.accounts.adapter.security.SecuredWebMvcTestConfig;
import pt.ua.tqs.barkito.accounts.models.Role;
import pt.ua.tqs.barkito.maintenance.application.TicketDetails;
import pt.ua.tqs.barkito.maintenance.application.TicketService;
import pt.ua.tqs.barkito.maintenance.models.Ticket;
import pt.ua.tqs.barkito.maintenance.models.TicketStatus;
import pt.ua.tqs.barkito.maintenance.models.TicketType;

@WebMvcTest(TicketController.class)
@Import(SecuredWebMvcTestConfig.class)
class TicketControllerTest {

  private static final Instant OPENED = Instant.parse("2026-11-26T17:20:00Z");

  @Autowired private MockMvc mockMvc;

  @MockitoBean private TicketService ticketService;

  @Test
  void anUnassignedTicketHasNoTechnician() throws Exception {
    Ticket charge =
        new Ticket(
            UUID.randomUUID(),
            UUID.randomUUID(),
            TicketType.CHARGE,
            TicketStatus.OPEN,
            null,
            OPENED,
            OPENED,
            null,
            null);
    when(ticketService.findAll())
        .thenReturn(List.of(new TicketDetails(charge, "B-12", null, List.of())));

    mockMvc
        .perform(get("/api/v1/tickets").with(as(Role.OPERATOR)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].technicianId").doesNotExist())
        .andExpect(jsonPath("$[0].onSiteDueAt").doesNotExist());
  }
}
