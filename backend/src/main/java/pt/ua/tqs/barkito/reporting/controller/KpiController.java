package pt.ua.tqs.barkito.reporting.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pt.ua.tqs.barkito.reporting.application.KpiService;

/** Client manager endpoint to read the business KPIs of a period (US-31). */
@RestController
@RequestMapping("/api/v1/kpis")
@Tag(name = "KPIs", description = "The client manager follows the business KPIs of the service")
public class KpiController {

  private final KpiService kpis;

  public KpiController(KpiService kpis) {
    this.kpis = kpis;
  }

  @Operation(
      summary = "The business KPIs of a period",
      description =
          "US-31: utilisation, availability against the SLA (BR18), trips per day and time to"
              + " repair, for the whole period and for each of its weeks. Days are in Lisbon time."
              + " A period that includes today counts until now.")
  @ApiResponse(responseCode = "200", description = "The KPIs")
  @ApiResponse(responseCode = "400", description = "A date is missing or not yyyy-MM-dd")
  @ApiResponse(
      responseCode = "422",
      description = "The period starts after it ends, ends in the future or has over 366 days")
  @GetMapping
  public KpisResponse kpis(
      @Parameter(description = "First day, yyyy-MM-dd")
          @RequestParam
          @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
          LocalDate from,
      @Parameter(description = "Last day, included, yyyy-MM-dd")
          @RequestParam
          @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
          LocalDate to) {
    return KpisResponse.from(kpis.kpis(from, to));
  }
}
