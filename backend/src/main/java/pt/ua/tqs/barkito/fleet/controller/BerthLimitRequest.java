package pt.ua.tqs.barkito.fleet.controller;

import jakarta.validation.constraints.NotNull;

/**
 * How many boats the client manager lets moor at a dock (US-27). Its range depends on the dock, so
 * a value out of it is 422.
 */
public record BerthLimitRequest(@NotNull Integer limit) {}
