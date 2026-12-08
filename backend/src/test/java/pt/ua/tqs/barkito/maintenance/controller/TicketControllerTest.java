package pt.ua.tqs.barkito.maintenance.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static pt.ua.tqs.barkito.accounts.adapter.security.TestRoles.as;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import pt.ua.tqs.barkito.accounts.adapter.security.SecuredWebMvcTestConfig;
import pt.ua.tqs.barkito.accounts.models.Role;
import pt.ua.tqs.barkito.fleet.models.ProblemCategory;
import pt.ua.tqs.barkito.maintenance.application.TicketDetails;
import pt.ua.tqs.barkito.maintenance.application.TicketService;
import pt.ua.tqs.barkito.maintenance.models.Ticket;
import pt.ua.tqs.barkito.maintenance.models.TicketActionRefusedException;
import pt.ua.tqs.barkito.maintenance.models.TicketStatus;
import pt.ua.tqs.barkito.maintenance.models.TicketType;

@WebMvcTest(TicketController.class)
@Import(SecuredWebMvcTestConfig.class)
@Requirement("BRK-58")
class TicketControllerTest {

  private static final Instant OPENED = Instant.parse("2026-11-26T17:20:00Z");

  @Autowired private MockMvc mockMvc;

  @MockitoBean private TicketService ticketService;

  /** BRK-418 covers a REPAIR ticket; only a TOW ticket has an on-site deadline (BR18). */
  @Test
  void aTowTicketShowsItsDeadlineAndItsOnSiteDeadline() throws Exception {
    Ticket tow =
        new Ticket(
            UUID.randomUUID(),
            UUID.randomUUID(),
            TicketType.TOW,
            TicketStatus.OPEN,
            UUID.randomUUID(),
            OPENED,
            Instant.parse("2026-11-26T19:20:00Z"),
            Instant.parse("2026-11-26T17:50:00Z"),
            null);
    when(ticketService.findAll())
        .thenReturn(List.of(new TicketDetails(tow, "B-21", "Tiago Ferreira", List.of())));

    mockMvc
        .perform(get("/api/v1/tickets").with(as(Role.OPERATOR)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].dueAt").value("2026-11-26T19:20:00Z"))
        .andExpect(jsonPath("$[0].onSiteDueAt").value("2026-11-26T17:50:00Z"));
  }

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

  /** BRK-1309 covers a reassignment; this one covers a reassignment refused by the ticket. */
  @Test
  @Requirement("BRK-60")
  void reassigningAClosedTicketIs409() throws Exception {
    UUID id = UUID.randomUUID();
    UUID rui = UUID.randomUUID();
    when(ticketService.reassign(id, rui))
        .thenThrow(new TicketActionRefusedException("A closed ticket cannot be reassigned."));

    mockMvc
        .perform(
            put("/api/v1/tickets/{id}/technician", id)
                .with(as(Role.OPERATOR))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"technicianId\": \"%s\"}".formatted(rui)))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.detail").value("A closed ticket cannot be reassigned."));
  }

  /** US-38: a REPAIR ticket shows what the end user reported, and nothing when they did not. */
  @Requirement("BRK-61")
  @Test
  void aRepairTicketShowsTheProblemTheUserReported() throws Exception {
    Ticket reported = repairTicket();
    reported.reportProblem(ProblemCategory.ENGINE, "Noisy");
    Ticket silent = repairTicket();
    when(ticketService.findAll())
        .thenReturn(
            List.of(
                new TicketDetails(reported, "B-21", null, List.of()),
                new TicketDetails(silent, "B-22", null, List.of())));

    mockMvc
        .perform(get("/api/v1/tickets").with(as(Role.OPERATOR)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].reportedProblem.category").value("ENGINE"))
        .andExpect(jsonPath("$[0].reportedProblem.note").value("Noisy"))
        .andExpect(jsonPath("$[1].reportedProblem").doesNotExist());
  }

  private static Ticket repairTicket() {
    return new Ticket(
        UUID.randomUUID(),
        UUID.randomUUID(),
        TicketType.REPAIR,
        TicketStatus.OPEN,
        null,
        OPENED,
        OPENED,
        null,
        null);
  }
}
