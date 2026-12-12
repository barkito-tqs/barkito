package pt.ua.tqs.barkito.maintenance.controller;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import pt.ua.tqs.barkito.fleet.application.BerthNotFoundException;
import pt.ua.tqs.barkito.maintenance.application.FieldTechnicianNotFoundException;
import pt.ua.tqs.barkito.maintenance.application.TicketDetails;
import pt.ua.tqs.barkito.maintenance.application.TicketService;
import pt.ua.tqs.barkito.maintenance.models.Ticket;
import pt.ua.tqs.barkito.maintenance.models.TicketActionRefusedException;
import pt.ua.tqs.barkito.maintenance.models.TicketStatus;
import pt.ua.tqs.barkito.maintenance.models.TicketType;

@WebMvcTest(TechnicianTicketController.class)
@Import(SecuredWebMvcTestConfig.class)
@Requirement("BRK-59")
class TechnicianTicketControllerTest {

  private static final String TIAGO = "dev-technician";
  private static final Instant OPENED = Instant.parse("2026-11-26T08:00:00Z");

  @Autowired private MockMvc mockMvc;

  @MockitoBean private TicketService ticketService;

  private static Ticket openTicket() {
    return new Ticket(
        UUID.randomUUID(),
        UUID.randomUUID(),
        TicketType.CHARGE,
        TicketStatus.OPEN,
        UUID.randomUUID(),
        OPENED,
        OPENED.plusSeconds(7200),
        null,
        null);
  }

  private static String note(String text) {
    return """
        {"text": "%s"}
        """
        .formatted(text);
  }

  @Test
  void anAccountThatIsNotATechnicianGets404() throws Exception {
    when(ticketService.findAssignedTo(TIAGO)).thenThrow(new FieldTechnicianNotFoundException());

    mockMvc
        .perform(get("/api/v1/technician/tickets").with(as(Role.TECHNICIAN, TIAGO)))
        .andExpect(status().isNotFound());
  }

  @Test
  void aBlankNoteIsRefusedWith400() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/technician/tickets/{id}/notes", UUID.randomUUID())
                .with(as(Role.TECHNICIAN, TIAGO))
                .contentType(MediaType.APPLICATION_JSON)
                .content(note(" ")))
        .andExpect(status().isBadRequest());
    verifyNoInteractions(ticketService);
  }

  @Test
  void aNoteOf1000CharactersIsAcceptedAndOneOf1001Is400() throws Exception {
    Ticket repair = openTicket();
    String longest = "a".repeat(1000);
    when(ticketService.addNote(TIAGO, repair.id(), longest))
        .thenReturn(new TicketDetails(repair, "B-03", "Tiago Ferreira", List.of()));

    mockMvc
        .perform(
            post("/api/v1/technician/tickets/{id}/notes", repair.id())
                .with(as(Role.TECHNICIAN, TIAGO))
                .contentType(MediaType.APPLICATION_JSON)
                .content(note(longest)))
        .andExpect(status().isCreated());
    mockMvc
        .perform(
            post("/api/v1/technician/tickets/{id}/notes", repair.id())
                .with(as(Role.TECHNICIAN, TIAGO))
                .contentType(MediaType.APPLICATION_JSON)
                .content(note(longest + "a")))
        .andExpect(status().isBadRequest());
  }

  /**
   * BRK-685 covers a closing refused by the boat; this one covers a closing refused by the ticket.
   */
  @Test
  void closingAnAlreadyClosedTicketIs409() throws Exception {
    UUID id = UUID.randomUUID();
    when(ticketService.close(TIAGO, id, null))
        .thenThrow(new TicketActionRefusedException("This ticket is already closed."));

    mockMvc
        .perform(
            post("/api/v1/technician/tickets/{id}/closure", id).with(as(Role.TECHNICIAN, TIAGO)))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.detail").value("This ticket is already closed."));
  }

  private static Ticket openTow() {
    return new Ticket(
        UUID.randomUUID(),
        UUID.randomUUID(),
        TicketType.TOW,
        TicketStatus.OPEN,
        UUID.randomUUID(),
        OPENED,
        OPENED.plusSeconds(7200),
        OPENED.plusSeconds(1800),
        null);
  }

  @Test
  @Requirement("BRK-67")
  void theArrivalOnSiteIsRecorded() throws Exception {
    Ticket tow = openTow();
    tow.recordArrival(OPENED.plusSeconds(600));
    UUID dock = UUID.randomUUID();
    when(ticketService.recordArrival(TIAGO, tow.id()))
        .thenReturn(new TicketDetails(tow, "B-21", "Tiago Ferreira", List.of(), dock));

    mockMvc
        .perform(
            post("/api/v1/technician/tickets/{id}/arrival", tow.id())
                .with(as(Role.TECHNICIAN, TIAGO)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.arrivedAt").value("2026-11-26T08:10:00Z"))
        .andExpect(jsonPath("$.onSiteOverdue").value(false))
        .andExpect(jsonPath("$.boatDockId").value(dock.toString()));
  }

  @Test
  @Requirement("BRK-67")
  void aTowTicketIsClosedWithTheBerthTheBoatIsMooredIn() throws Exception {
    Ticket tow = openTow();
    UUID berth = UUID.randomUUID();
    when(ticketService.close(TIAGO, tow.id(), berth))
        .thenReturn(new TicketDetails(tow, "B-21", "Tiago Ferreira", List.of()));

    mockMvc
        .perform(
            post("/api/v1/technician/tickets/{id}/closure", tow.id())
                .with(as(Role.TECHNICIAN, TIAGO))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"berthId": "%s"}
                    """
                        .formatted(berth)))
        .andExpect(status().isOk());
    verify(ticketService).close(TIAGO, tow.id(), berth);
  }

  @Test
  @Requirement("BRK-67")
  void closingWithABerthThatDoesNotExistIs404() throws Exception {
    UUID id = UUID.randomUUID();
    UUID berth = UUID.randomUUID();
    when(ticketService.close(TIAGO, id, berth)).thenThrow(new BerthNotFoundException(berth));

    mockMvc
        .perform(
            post("/api/v1/technician/tickets/{id}/closure", id)
                .with(as(Role.TECHNICIAN, TIAGO))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"berthId": "%s"}
                    """
                        .formatted(berth)))
        .andExpect(status().isNotFound());
  }
}
