package pt.ua.tqs.barkito.reporting.controller;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import pt.ua.tqs.barkito.reporting.models.KpiSummary;

/** The KPIs of a period or of one of its weeks, as the API returns them (US-31). */
public record KpiSummaryResponse(
    LocalDate from,
    LocalDate to,
    int trips,
    double tripsPerDay,
    @Schema(description = "From 0 to 1; null when no boat was offered", nullable = true)
        Double utilisation,
    int ticketsDue,
    int ticketsClosedInTime,
    @Schema(description = "From 0 to 1; null when no ticket was due", nullable = true)
        Double availability,
    int repairsClosed,
    @Schema(description = "In operating hours; null when no repair was closed", nullable = true)
        Double averageRepairHours) {

  static KpiSummaryResponse from(KpiSummary summary) {
    return new KpiSummaryResponse(
        summary.period().from(),
        summary.period().to(),
        summary.trips(),
        summary.tripsPerDay(),
        summary.utilisation(),
        summary.ticketsDue(),
        summary.ticketsClosedInTime(),
        summary.availability(),
        summary.repairsClosed(),
        summary.averageRepairHours());
  }
}
