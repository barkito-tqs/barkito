package pt.ua.tqs.barkito.fleet.application;

/** A dock as the client manager sees it (US-27): its boats and how many it can still take. */
public record DockBerths(DockDetails details, long mooredBoats, long freeBerths) {}
