package pt.ua.tqs.barkito.reporting.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pt.ua.tqs.barkito.reporting.application.TechnicalMetricsService;
import pt.ua.tqs.barkito.reporting.models.MetricsWindow;

/** Client manager endpoint to read the platform's technical metrics (US-32). */
@RestController
@RequestMapping("/api/v1/technical-metrics")
@Tag(
    name = "Technical metrics",
    description = "The client manager follows the platform's technical metrics")
public class TechnicalMetricsController {

  private static final String DEFAULT_WINDOW = "24h";

  private final TechnicalMetricsService metrics;

  public TechnicalMetricsController(TechnicalMetricsService metrics) {
    this.metrics = metrics;
  }

  @Operation(
      summary = "The technical metrics of a window",
      description =
          "US-32: API latency p95, API error rate and telemetry lag over the last hour, 24 hours"
              + " or 7 days, with the SLO1 to SLO3 bounds and whether each figure meets them. A"
              + " figure with nothing to measure has a null value.")
  @ApiResponse(responseCode = "200", description = "The technical metrics")
  @ApiResponse(responseCode = "400", description = "The window is not 1h, 24h or 7d")
  @ApiResponse(responseCode = "503", description = "The metrics store cannot be reached")
  @GetMapping
  public TechnicalMetricsResponse technicalMetrics(
      @Parameter(description = "The window: 1h, 24h or 7d; default 24h")
          @RequestParam(defaultValue = DEFAULT_WINDOW)
          String window) {
    return TechnicalMetricsResponse.from(metrics.metrics(MetricsWindow.fromCode(window)));
  }
}
