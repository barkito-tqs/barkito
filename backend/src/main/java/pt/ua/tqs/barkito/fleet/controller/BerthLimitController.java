package pt.ua.tqs.barkito.fleet.controller;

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
import pt.ua.tqs.barkito.fleet.application.BerthLimitService;

/** Client manager endpoints to read and change how many boats each dock takes (US-27). */
@RestController
@RequestMapping("/api/v1/docks")
@Tag(name = "Berth limits", description = "The client manager sets how many boats each dock takes")
public class BerthLimitController {

  private final BerthLimitService berthLimits;

  public BerthLimitController(BerthLimitService berthLimits) {
    this.berthLimits = berthLimits;
  }

  @Operation(
      summary = "List the berth limits",
      description =
          "US-27: every dock, by name, with its physical berths, its berth limit, the boats moored"
              + " there and its free berths (BR14).")
  @ApiResponse(responseCode = "200", description = "The docks")
  @GetMapping("/berth-limits")
  public List<DockBerthsResponse> list() {
    return berthLimits.findAll().stream().map(DockBerthsResponse::from).toList();
  }

  @Operation(
      summary = "Change the berth limit of a dock",
      description =
          "US-27: how many boats may moor at the dock, from 0 (closed) to its physical berths. At"
              + " the limit no trip can end there (BR14). Boats already moored stay, and berths out"
              + " of service stay so.")
  @ApiResponse(responseCode = "200", description = "The dock with its new limit")
  @ApiResponse(responseCode = "400", description = "The limit is missing or malformed")
  @ApiResponse(responseCode = "404", description = "No dock with this id")
  @ApiResponse(
      responseCode = "422",
      description = "A limit below 0 or above the dock's physical berths")
  @PutMapping("/{id}/berth-limit")
  public DockBerthsResponse change(
      @PathVariable UUID id, @Valid @RequestBody BerthLimitRequest request) {
    return DockBerthsResponse.from(berthLimits.change(id, request.limit()));
  }
}
