package pt.ua.tqs.barkito.payments.controller;

import jakarta.validation.constraints.NotBlank;

/** The id of the card setup the web UI confirmed. */
public record SaveCardRequest(@NotBlank String setupId) {}
