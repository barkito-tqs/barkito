package pt.ua.tqs.barkito.rules.models;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalTime;
import java.util.Objects;
import java.util.UUID;

/**
 * The rules of use that apply to every trip (US-26): the maximum trip duration (BR12) and the
 * operating hours (BR6). There is a single row, with the fixed id {@link #ID}.
 */
@Entity
@Table(name = "usage_rules")
public class UsageRules {

  /** The id of the single row, seeded by the V15 migration. */
  public static final UUID ID = UUID.fromString("00000000-0000-4000-8000-000000000001");

  @Id private UUID id;

  @Column(name = "max_trip_minutes")
  private int maxTripMinutes;

  @Column(name = "opens_at")
  private LocalTime opensAt;

  @Column(name = "closes_at")
  private LocalTime closesAt;

  @Column(name = "updated_at")
  private Instant updatedAt;

  protected UsageRules() {}

  /** Replaces the maximum and the hours with those of {@code rules}, changed at {@code now}. */
  public void change(RulesOfUse rules, Instant now) {
    Objects.requireNonNull(rules);
    Objects.requireNonNull(now);
    this.maxTripMinutes = rules.maxTripMinutes();
    this.opensAt = rules.operatingHours().opensAt();
    this.closesAt = rules.operatingHours().closesAt();
    this.updatedAt = now;
  }

  public int maxTripMinutes() {
    return maxTripMinutes;
  }

  public OperatingHours operatingHours() {
    return new OperatingHours(opensAt, closesAt);
  }
}
