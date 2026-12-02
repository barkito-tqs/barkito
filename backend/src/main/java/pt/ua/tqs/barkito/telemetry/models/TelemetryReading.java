package pt.ua.tqs.barkito.telemetry.models;

import pt.ua.tqs.barkito.fleet.models.BoatStatus;

/** A validated telemetry reading: the code of the boat that sent it and the status it reported. */
public record TelemetryReading(String boatCode, BoatStatus status) {}
