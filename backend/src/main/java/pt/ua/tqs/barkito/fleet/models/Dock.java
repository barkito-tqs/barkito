package pt.ua.tqs.barkito.fleet.models;

import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.Objects;
import java.util.UUID;

/**
 * A dock where trips start and end (US-04). Its berths are stored apart, in the {@link
 * BerthRepository}; the district is optional.
 */
@Entity
@Table(name = "dock")
public class Dock {

  /** US-04: a dock has at least one berth. */
  public static final int MIN_BERTHS = 1;

  /** US-04: a dock has at most ten berths (agreed for US-04, not yet in the BR table). */
  public static final int MAX_BERTHS = 10;

  @Id private UUID id;

  private String name;

  private String district;

  @Embedded private Position position;

  /** US-27: the most boats the client lets moor at the dock (BR14), from 0 to its berths. */
  @Column(name = "berth_limit", nullable = false)
  private int berthLimit;

  protected Dock() {}

  public Dock(UUID id, String name, String district, Position position, int berthLimit) {
    Objects.requireNonNull(id);
    Objects.requireNonNull(name);
    Objects.requireNonNull(position);
    if (name.isBlank()) {
      throw new IllegalArgumentException("A dock needs a name");
    }
    this.id = id;
    this.name = name;
    this.district = district;
    this.position = position;
    this.berthLimit = berthLimit;
  }

  /**
   * A new dock with a random id; the name and district are trimmed, a blank district is none. It
   * takes as many boats as it has berths until the client manager changes the limit (US-27).
   */
  public static Dock register(String name, String district, Position position, int berthCount) {
    String trimmedDistrict = district == null || district.isBlank() ? null : district.strip();
    return new Dock(UUID.randomUUID(), name.strip(), trimmedDistrict, position, berthCount);
  }

  /** Whether a dock may have this many berths in total (US-04). */
  public static boolean allowsBerthCount(int berths) {
    return berths >= MIN_BERTHS && berths <= MAX_BERTHS;
  }

  /**
   * US-27: sets how many boats may moor at the dock. The limit may be below the boats already
   * moored, which stay; the dock is then full until enough of them leave.
   */
  public void setBerthLimit(int limit, int physicalBerths) {
    if (limit < 0 || limit > physicalBerths) {
      throw InvalidBerthCountException.limitOutOfRange(this, limit, physicalBerths);
    }
    this.berthLimit = limit;
  }

  public UUID id() {
    return id;
  }

  public String name() {
    return name;
  }

  public String district() {
    return district;
  }

  public Position position() {
    return position;
  }

  public int berthLimit() {
    return berthLimit;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof Dock dock && id.equals(dock.id);
  }

  @Override
  public int hashCode() {
    return id.hashCode();
  }

  @Override
  public String toString() {
    return "Dock[id=%s, name=%s, district=%s, position=%s]".formatted(id, name, district, position);
  }
}
