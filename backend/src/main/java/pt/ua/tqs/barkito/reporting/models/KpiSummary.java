package pt.ua.tqs.barkito.reporting.models;

/**
 * The business KPIs of a period (US-31). Ratios go from 0 to 1. A figure with nothing to measure is
 * null, not zero.
 *
 * @param trips the trips that started in the period
 * @param tripsPerDay the average of the trips over the days of the period
 * @param utilisation the trip time over the operating time of the boats in service
 * @param ticketsDue the tickets whose SLA deadline passed in the period (BR18)
 * @param ticketsClosedInTime how many of those were closed by their deadline
 * @param availability the share of the tickets due that were closed by their deadline
 * @param repairsClosed the REPAIR tickets closed in the period
 * @param averageRepairHours the average time to close them, in operating hours
 */
public record KpiSummary(
    KpiPeriod period,
    int trips,
    double tripsPerDay,
    Double utilisation,
    int ticketsDue,
    int ticketsClosedInTime,
    Double availability,
    int repairsClosed,
    Double averageRepairHours) {}
