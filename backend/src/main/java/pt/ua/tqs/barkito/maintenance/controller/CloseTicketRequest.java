package pt.ua.tqs.barkito.maintenance.controller;

import java.util.UUID;

/** US-25: the berth a towed or brought back boat was moored in; none for other tickets. */
public record CloseTicketRequest(UUID berthId) {}
