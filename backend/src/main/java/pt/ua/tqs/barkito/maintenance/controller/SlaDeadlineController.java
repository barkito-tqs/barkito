package pt.ua.tqs.barkito.maintenance.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pt.ua.tqs.barkito.maintenance.application.SlaService;

/** Client manager endpoints to read and change the SLA deadline of each ticket type (US-28). */
@RestController
@RequestMapping("/api/v1/sla-deadlines")
@Tag(name = "SLA deadlines", description = "The client manager sets the agreed SLA deadlines")
public class SlaDeadlineController {

  private final SlaService slaDeadlines;

  public SlaDeadlineController(SlaService slaDeadlines) {
    this.slaDeadlines = slaDeadlines;
  }

  @Operation(
      summary = "The SLA deadlines in force",
      description = "US-28: the time to close a ticket of each type, in minutes (BR18).")
  @ApiResponse(responseCode = "200", description = "The SLA deadlines")
  @GetMapping
  public SlaDeadlinesResponse current() {
    return SlaDeadlinesResponse.from(slaDeadlines.current());
  }

  @Operation(
      summary = "Change the SLA deadlines",
      description =
          "US-28: replaces the deadline of every ticket type (last write wins). They apply to the"
              + " tickets opened afterwards; open tickets keep theirs. Towing still has to be on"
              + " site within 30 minutes.")
  @ApiResponse(responseCode = "200", description = "The SLA deadlines now in force")
  @ApiResponse(responseCode = "400", description = "The body is missing or malformed")
  @ApiResponse(
      responseCode = "422",
      description =
          "A ticket type without a deadline, a deadline of 0 minutes or less, or a TOW deadline"
              + " of 30 minutes or less")
  @PutMapping
  public SlaDeadlinesResponse change(@Valid @RequestBody SlaDeadlinesRequest request) {
    return SlaDeadlinesResponse.from(slaDeadlines.change(request.toDeadlines()));
  }
}
