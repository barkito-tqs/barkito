package pt.ua.tqs.barkito.reporting.controller;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.util.List;
import pt.ua.tqs.barkito.reporting.models.ServiceKpis;

/** The business KPIs of the period the client manager chose (US-31). */
public record KpisResponse(
    LocalDate from,
    LocalDate to,
    KpiSummaryResponse total,
    @Schema(description = "Monday to Sunday, the first and the last cut at the ends of the period")
        List<KpiSummaryResponse> weeks,
    List<TripsOnDayResponse> tripsPerDay,
    @Schema(description = "The boats in service now") int boatsInService,
    @Schema(description = "The SLA deadline of a REPAIR ticket now, in operating hours")
        double repairDeadlineHours) {

  /** The trips that started on a day. */
  public record TripsOnDayResponse(LocalDate day, int trips) {}

  static KpisResponse from(ServiceKpis kpis) {
    return new KpisResponse(
        kpis.total().period().from(),
        kpis.total().period().to(),
        KpiSummaryResponse.from(kpis.total()),
        kpis.weeks().stream().map(KpiSummaryResponse::from).toList(),
        kpis.tripsPerDay().stream()
            .map(day -> new TripsOnDayResponse(day.day(), day.trips()))
            .toList(),
        kpis.boatsInService(),
        kpis.repairDeadlineHours());
  }
}
