package pt.ua.tqs.barkito.fleet.repository;

import java.util.UUID;

/** How many berths of a dock can take a boat now, within its berth limit (BR14). */
public record FreeBerthCount(UUID dockId, long freeBerths) {}
