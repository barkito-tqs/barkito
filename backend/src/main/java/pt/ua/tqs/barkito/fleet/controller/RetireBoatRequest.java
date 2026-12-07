package pt.ua.tqs.barkito.fleet.controller;

import jakarta.validation.constraints.NotNull;
import pt.ua.tqs.barkito.fleet.models.RetirementReason;

/** US-06: why the boat leaves the fleet for good. */
public record RetireBoatRequest(@NotNull RetirementReason reason) {}
