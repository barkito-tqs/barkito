package pt.ua.tqs.barkito.maintenance.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import pt.ua.tqs.barkito.maintenance.application.TicketService;

/**
 * Endpoints of the signed-in Field Technician (US-22, US-25): their own tickets only. The
 * technician is identified by the subject of their token.
 */
@RestController
@RequestMapping("/api/v1/technician/tickets")
@Tag(name = "Maintenance", description = "Tickets for Field Technicians")
public class TechnicianTicketController {

  private final TicketService ticketService;

  public TechnicianTicketController(TicketService ticketService) {
    this.ticketService = ticketService;
  }

  @Operation(
      summary = "List my tickets",
      description = "US-22: the open tickets assigned to me, the most urgent SLA deadline first.")
  @ApiResponse(responseCode = "200", description = "My open tickets")
  @ApiResponse(responseCode = "404", description = "The account is not a Field Technician")
  @GetMapping
  public List<TicketResponse> list(@AuthenticationPrincipal Jwt jwt) {
    return ticketService.findAssignedTo(jwt.getSubject()).stream()
        .map(TicketResponse::from)
        .toList();
  }

  @Operation(
      summary = "Add a note to one of my tickets",
      description = "US-22: records what I did or found; the ticket stays open.")
  @ApiResponse(responseCode = "201", description = "The ticket with its notes")
  @ApiResponse(responseCode = "400", description = "Missing or too long text")
  @ApiResponse(responseCode = "404", description = "Not one of my tickets")
  @ApiResponse(responseCode = "409", description = "The ticket is already closed")
  @PostMapping("/{id}/notes")
  @ResponseStatus(HttpStatus.CREATED)
  public TicketResponse addNote(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID id,
      @Valid @RequestBody AddNoteRequest request) {
    return TicketResponse.from(ticketService.addNote(jwt.getSubject(), id, request.text()));
  }

  @Operation(
      summary = "Record my arrival on site",
      description =
          "US-25: for a TOW ticket. Arriving past the on-site deadline (30 min, BR18) alerts the"
              + " operator.")
  @ApiResponse(responseCode = "200", description = "The ticket with the arrival time")
  @ApiResponse(responseCode = "404", description = "Not one of my tickets")
  @ApiResponse(
      responseCode = "409",
      description = "Not a TOW ticket, already closed or the arrival is already recorded")
  @PostMapping("/{id}/arrival")
  public TicketResponse recordArrival(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
    return TicketResponse.from(ticketService.recordArrival(jwt.getSubject(), id));
  }

  @Operation(
      summary = "Close one of my tickets",
      description =
          "US-22: CHARGE moves the plugged-in boat to CHARGING; REPAIR returns the boat to service"
              + " following BR20. US-25: TOW and RETURN moor the boat in the chosen berth, after"
              + " which it follows BR20; a TOW ticket closes once the arrival on site is recorded."
              + " The closing time is recorded.")
  @ApiResponse(responseCode = "200", description = "The closed ticket")
  @ApiResponse(responseCode = "404", description = "Not one of my tickets, or no such berth")
  @ApiResponse(
      responseCode = "409",
      description =
          "Already closed, a TOW ticket without the arrival, a TOW or RETURN ticket without a free"
              + " berth at the boat's dock or with that dock at its berth limit (BR14), a boat not plugged in or still reporting a fault")
  @PostMapping("/{id}/closure")
  public TicketResponse close(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID id,
      @RequestBody(required = false) CloseTicketRequest request) {
    UUID berthId = request == null ? null : request.berthId();
    return TicketResponse.from(ticketService.close(jwt.getSubject(), id, berthId));
  }
}
