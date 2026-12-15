package pt.ua.tqs.barkito.reporting.models;

import java.util.List;

/**
 * The business KPIs the client manager reports to the city council (US-31).
 *
 * @param total the KPIs of the whole period
 * @param weeks the KPIs of each week of the period
 * @param tripsPerDay the trips of every day of the period, those without trips included
 * @param boatsInService the boats in service now, which the utilisation is measured against
 * @param repairDeadlineHours the SLA deadline of a REPAIR ticket now, in operating hours (BR18)
 */
public record ServiceKpis(
    KpiSummary total,
    List<KpiSummary> weeks,
    List<TripsOnDay> tripsPerDay,
    int boatsInService,
    double repairDeadlineHours) {}
