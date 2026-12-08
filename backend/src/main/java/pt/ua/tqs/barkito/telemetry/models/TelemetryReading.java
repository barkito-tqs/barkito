package pt.ua.tqs.barkito.telemetry.models;

import java.time.Instant;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;

/**
 * A validated telemetry reading: the code of the boat that sent it, the instant it sent it (the
 * contract envelope's timestamp) and the status it reported.
 */
public record TelemetryReading(String boatCode, Instant sentAt, BoatStatus status) {}
