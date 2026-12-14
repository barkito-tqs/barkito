package pt.ua.tqs.barkito.fleet.controller;

import jakarta.validation.constraints.NotNull;

/** US-41: whether the berth is in service (true) or out of service (false). */
public record BerthServiceRequest(@NotNull Boolean inService) {}
