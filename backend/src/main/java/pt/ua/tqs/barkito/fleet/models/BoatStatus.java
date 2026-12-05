package pt.ua.tqs.barkito.fleet.models;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * The latest telemetry reading of a boat. The dock and the position may be unknown (null), for
 * example when the boat is on the canal or has no GPS fix. Telemetry reports the dock, never the
 * berth: the berth is chosen by a person and kept on the {@link Boat}.
 */
@Embeddable
public record BoatStatus(
    int batteryPercent,
    UUID dockId,
    Position position,
    boolean locked,
    boolean pluggedIn,
    @JdbcTypeCode(SqlTypes.ARRAY) @Column(columnDefinition = "text[]") List<String> faults) {

  private static final int MIN_BATTERY_PERCENT = 0;
  private static final int MAX_BATTERY_PERCENT = 100;

  public BoatStatus {
    if (batteryPercent < MIN_BATTERY_PERCENT || batteryPercent > MAX_BATTERY_PERCENT) {
      throw new IllegalArgumentException(
          "batteryPercent must be between 0 and 100: " + batteryPercent);
    }
    faults = List.copyOf(faults);
  }

  public boolean hasFault() {
    return !faults.isEmpty();
  }
}
