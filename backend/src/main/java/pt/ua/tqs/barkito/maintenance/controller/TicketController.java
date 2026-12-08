package pt.ua.tqs.barkito.maintenance.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pt.ua.tqs.barkito.maintenance.application.TicketService;

/**
 * Operator endpoints for maintenance tickets (US-21) and their reassignment (US-23). Tickets are
 * opened by the fleet's events.
 */
@RestController
@RequestMapping("/api/v1/tickets")
@Tag(name = "Maintenance", description = "Tickets for Field Technicians")
public class TicketController {

  private final TicketService ticketService;

  public TicketController(TicketService ticketService) {
    this.ticketService = ticketService;
  }

  @Operation(
      summary = "List the tickets",
      description =
          "US-21: every ticket, ordered by SLA deadline, with its technician (BR17) and deadlines"
              + " (BR18).")
  @GetMapping
  public List<TicketResponse> list() {
    return ticketService.findAll().stream().map(TicketResponse::from).toList();
  }

  @Operation(
      summary = "Reassign a ticket",
      description =
          "US-23: hands an open ticket to another Field Technician, who then sees it in their list."
              + " The SLA deadlines do not change, and the maximum of open tickets (BR17) does not"
              + " apply.")
  @ApiResponse(responseCode = "200", description = "The ticket with its new technician")
  @ApiResponse(responseCode = "400", description = "No technician given")
  @ApiResponse(responseCode = "404", description = "No ticket or no technician with this id")
  @ApiResponse(responseCode = "409", description = "The ticket is closed")
  @PutMapping("/{id}/technician")
  public TicketResponse reassign(
      @PathVariable UUID id, @Valid @RequestBody ReassignTicketRequest request) {
    return TicketResponse.from(ticketService.reassign(id, request.technicianId()));
  }
}
