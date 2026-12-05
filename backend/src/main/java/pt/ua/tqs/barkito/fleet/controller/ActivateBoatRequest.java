package pt.ua.tqs.barkito.fleet.controller;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/** The berth the operator chose to put a boat into service in (BR19). */
public record ActivateBoatRequest(@NotNull UUID berthId) {}
