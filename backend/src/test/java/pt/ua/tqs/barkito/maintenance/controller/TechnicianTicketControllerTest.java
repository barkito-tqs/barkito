package pt.ua.tqs.barkito.maintenance.controller;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import pt.ua.tqs.barkito.accounts.adapter.security.SecuredWebMvcTestConfig;
import pt.ua.tqs.barkito.accounts.models.Role;
import pt.ua.tqs.barkito.fleet.models.BoatTransitionRefusedException;
import pt.ua.tqs.barkito.maintenance.application.FieldTechnicianNotFoundException;
import pt.ua.tqs.barkito.maintenance.application.TicketDetails;
import pt.ua.tqs.barkito.maintenance.application.TicketNotFoundException;
import pt.ua.tqs.barkito.maintenance.application.TicketService;
import pt.ua.tqs.barkito.maintenance.models.Ticket;
import pt.ua.tqs.barkito.maintenance.models.TicketActionRefusedException;
import pt.ua.tqs.barkito.maintenance.models.TicketNote;
import pt.ua.tqs.barkito.maintenance.models.TicketStatus;
import pt.ua.tqs.barkito.maintenance.models.TicketType;

@WebMvcTest(TechnicianTicketController.class)
@Import(SecuredWebMvcTestConfig.class)
class TechnicianTicketControllerTest {

  private static final String TIAGO = "dev-technician";
  private static final Instant OPENED = Instant.parse("2026-11-26T08:00:00Z");
  private static final Instant CLOSED = Instant.parse("2026-11-26T09:40:00Z");

  @Autowired private MockMvc mockMvc;

  @MockitoBean private TicketService ticketService;

  private static Ticket ticket(TicketStatus status, Instant closedAt) {
    return new Ticket(
        UUID.randomUUID(),
        UUID.randomUUID(),
        TicketType.CHARGE,
        status,
        UUID.randomUUID(),
        OPENED,
        OPENED.plusSeconds(7200),
        null,
        closedAt);
  }

  private static String note(String text) {
    return """
        {"text": "%s"}
        """
        .formatted(text);
  }

  @Test
  void theTechnicianSeesTheirTicketsWithBoatCodeAndNotes() throws Exception {
    Ticket charge = ticket(TicketStatus.OPEN, null);
    TicketNote note = TicketNote.write(charge.id(), charge.technicianId(), "On my way", OPENED);
    when(ticketService.findAssignedTo(TIAGO))
        .thenReturn(List.of(new TicketDetails(charge, "B-12", "Tiago Ferreira", List.of(note))));

    mockMvc
        .perform(get("/api/v1/technician/tickets").with(as(Role.TECHNICIAN, TIAGO)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(1)))
        .andExpect(jsonPath("$[0].boatCode").value("B-12"))
        .andExpect(jsonPath("$[0].type").value("CHARGE"))
        .andExpect(jsonPath("$[0].notes[0].text").value("On my way"))
        .andExpect(jsonPath("$[0].notes[0].createdAt").value("2026-11-26T08:00:00Z"))
        .andExpect(jsonPath("$[0].closedAt").doesNotExist());
  }

  @Test
  void anAccountThatIsNotATechnicianGets404() throws Exception {
    when(ticketService.findAssignedTo(TIAGO)).thenThrow(new FieldTechnicianNotFoundException());

    mockMvc
        .perform(get("/api/v1/technician/tickets").with(as(Role.TECHNICIAN, TIAGO)))
        .andExpect(status().isNotFound());
  }

  @Test
  void addingANoteReturns201WithTheTicket() throws Exception {
    Ticket repair = ticket(TicketStatus.OPEN, null);
    when(ticketService.addNote(TIAGO, repair.id(), "Needs the workshop"))
        .thenReturn(new TicketDetails(repair, "B-03", "Tiago Ferreira", List.of()));

    mockMvc
        .perform(
            post("/api/v1/technician/tickets/{id}/notes", repair.id())
                .with(as(Role.TECHNICIAN, TIAGO))
                .contentType(MediaType.APPLICATION_JSON)
                .content(note("Needs the workshop")))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.status").value("OPEN"));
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
    Ticket repair = ticket(TicketStatus.OPEN, null);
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

  @Test
  void anotherTechniciansTicketIsNotFound() throws Exception {
    UUID id = UUID.randomUUID();
    when(ticketService.addNote(eq(TIAGO), eq(id), anyString()))
        .thenThrow(new TicketNotFoundException(id));

    mockMvc
        .perform(
            post("/api/v1/technician/tickets/{id}/notes", id)
                .with(as(Role.TECHNICIAN, TIAGO))
                .contentType(MediaType.APPLICATION_JSON)
                .content(note("Mine now")))
        .andExpect(status().isNotFound());
  }

  @Test
  void closingATicketReturnsItWithTheClosingTime() throws Exception {
    Ticket closed = ticket(TicketStatus.CLOSED, CLOSED);
    when(ticketService.close(TIAGO, closed.id()))
        .thenReturn(new TicketDetails(closed, "B-12", "Tiago Ferreira", List.of()));

    mockMvc
        .perform(
            post("/api/v1/technician/tickets/{id}/closure", closed.id())
                .with(as(Role.TECHNICIAN, TIAGO)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("CLOSED"))
        .andExpect(jsonPath("$.closedAt").value("2026-11-26T09:40:00Z"));
  }

  @Test
  void aClosureRefusedByTheTicketOrTheBoatIs409() throws Exception {
    UUID closed = UUID.randomUUID();
    UUID faulty = UUID.randomUUID();
    when(ticketService.close(TIAGO, closed))
        .thenThrow(new TicketActionRefusedException("This ticket is already closed."));
    when(ticketService.close(TIAGO, faulty))
        .thenThrow(new BoatTransitionRefusedException("B-03 still reports a fault: MOTOR."));

    mockMvc
        .perform(
            post("/api/v1/technician/tickets/{id}/closure", closed)
                .with(as(Role.TECHNICIAN, TIAGO)))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.detail").value("This ticket is already closed."));
    mockMvc
        .perform(
            post("/api/v1/technician/tickets/{id}/closure", faulty)
                .with(as(Role.TECHNICIAN, TIAGO)))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.detail").value("B-03 still reports a fault: MOTOR."));
  }
}
