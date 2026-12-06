package pt.ua.tqs.barkito.trips.port;

import java.util.UUID;
import pt.ua.tqs.barkito.trips.models.OvertimeWarning;

/**
 * BR12: what the end user is told about the maximum duration of their trip: the warning, the trip,
 * its maximum and the price of each minute of overtime, in cents.
 */
public record OvertimeWarningNotice(
    OvertimeWarning type, UUID tripId, int maxMinutes, int overtimeCentsPerMinute) {}
