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
import pt.ua.tqs.barkito.maintenance.application.FieldTechnicianService;

/** Operator endpoints for the Field Technicians and the dock each is in charge of (US-39). */
@RestController
@RequestMapping("/api/v1/technicians")
@Tag(name = "Maintenance", description = "Tickets for Field Technicians")
public class FieldTechnicianController {

  private final FieldTechnicianService technicianService;

  public FieldTechnicianController(FieldTechnicianService technicianService) {
    this.technicianService = technicianService;
  }

  @Operation(
      summary = "List the Field Technicians",
      description = "US-39: every Field Technician with their assigned dock, by name.")
  @GetMapping
  public List<FieldTechnicianResponse> list() {
    return technicianService.findAll().stream().map(FieldTechnicianResponse::from).toList();
  }

  @Operation(
      summary = "Move a Field Technician to a dock",
      description =
          "US-39: each technician is in charge of one dock and a dock has at most one technician."
              + " New tickets follow the move (BR17); open tickets keep their technician.")
  @ApiResponse(responseCode = "200", description = "The technician with their new dock")
  @ApiResponse(responseCode = "400", description = "No dock given")
  @ApiResponse(responseCode = "404", description = "No technician or no dock with this id")
  @ApiResponse(responseCode = "409", description = "The dock already has a technician")
  @PutMapping("/{id}/dock")
  public FieldTechnicianResponse assignDock(
      @PathVariable UUID id, @Valid @RequestBody AssignDockRequest request) {
    return FieldTechnicianResponse.from(technicianService.assignDock(id, request.dockId()));
  }
}
