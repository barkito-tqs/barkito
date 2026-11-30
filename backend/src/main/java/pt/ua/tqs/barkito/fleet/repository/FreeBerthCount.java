package pt.ua.tqs.barkito.fleet.repository;

import java.util.UUID;

/** How many berths in service of a dock have no boat moored in them (BR14). */
public record FreeBerthCount(UUID dockId, long freeBerths) {}
