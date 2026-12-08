package pt.ua.tqs.barkito.maintenance.models;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import pt.ua.tqs.barkito.rules.models.OperatingHours;

/**
 * BR18: how long a Field Technician has to close a ticket of each type. The clock runs only within
 * the operating hours, except for towing, which also has to reach the boat within 30 minutes. The
 * client sets the closing deadlines (US-28, {@link SlaDeadlines}); the rest is fixed.
 */
public record SlaPolicy(
    TicketType type, Duration deadline, Duration onSiteDeadline, boolean clockRunsOutsideHours) {

  /** BR18: a towing technician must be on site within 30 minutes; the client cannot change it. */
  public static final Duration TOW_ON_SITE = Duration.ofMinutes(30);

  /**
   * BR18 defaults: TOW on site in 30 min and closed in 2 h; CHARGE 2 h; RETURN 4 h; REPAIR 24 h.
   */
  public static final Map<TicketType, SlaPolicy> DEFAULTS =
      Map.of(
          TicketType.TOW, of(TicketType.TOW, Duration.ofHours(2)),
          TicketType.CHARGE, of(TicketType.CHARGE, Duration.ofHours(2)),
          TicketType.RETURN, of(TicketType.RETURN, Duration.ofHours(4)),
          TicketType.REPAIR, of(TicketType.REPAIR, Duration.ofHours(24)));

  /**
   * BR18: the policy of a ticket type with the closing deadline the client set (US-28). Towing
   * alone has an on-site deadline and a clock that runs outside the operating hours.
   */
  public static SlaPolicy of(TicketType type, Duration deadline) {
    boolean towing = type == TicketType.TOW;
    return new SlaPolicy(type, deadline, towing ? TOW_ON_SITE : null, towing);
  }

  public SlaPolicy {
    Objects.requireNonNull(type);
    Objects.requireNonNull(deadline);
  }

  /** BR18: the SLA deadline of a ticket opened at {@code openedAt}. */
  public Instant dueAt(Instant openedAt, OperatingHours hours, ZoneId zone) {
    return clockRunsOutsideHours
        ? openedAt.plus(deadline)
        : hours.addOperatingTime(openedAt, deadline, zone);
  }

  /** BR18: when the technician must be on site, for the ticket types that have such a deadline. */
  public Optional<Instant> onSiteDueAt(Instant openedAt) {
    return Optional.ofNullable(onSiteDeadline).map(openedAt::plus);
  }
}
