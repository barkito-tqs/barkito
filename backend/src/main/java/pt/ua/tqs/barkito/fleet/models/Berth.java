package pt.ua.tqs.barkito.fleet.models;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.Objects;
import java.util.UUID;

/**
 * A numbered berth of a dock, where one boat moors and charges. Every berth has a charger. Berths
 * are in service by default (US-04); one out of service has failed and takes no boat, whatever the
 * dock's berth limit (US-27).
 */
@Entity
@Table(name = "berth")
public class Berth {

  @Id private UUID id;

  @Column(name = "dock_id", nullable = false)
  private UUID dockId;

  @Column(nullable = false)
  private int number;

  @Column(name = "in_service", nullable = false)
  private boolean inService;

  protected Berth() {}

  public Berth(UUID id, UUID dockId, int number, boolean inService) {
    Objects.requireNonNull(id);
    Objects.requireNonNull(dockId);
    if (number < 1) {
      throw new IllegalArgumentException("Berth numbers start at 1, got " + number);
    }
    this.id = id;
    this.dockId = dockId;
    this.number = number;
    this.inService = inService;
  }

  /** A new berth of the dock, in service. */
  public static Berth create(UUID dockId, int number) {
    return new Berth(UUID.randomUUID(), dockId, number, true);
  }

  public UUID id() {
    return id;
  }

  public UUID dockId() {
    return dockId;
  }

  public int number() {
    return number;
  }

  public boolean inService() {
    return inService;
  }

  /**
   * US-41: the operator puts the berth out of service when it fails, for example a broken charger,
   * and back in service once it is fixed. A berth out of service takes no boat (BR14, BR19); a boat
   * already moored in it stays until it leaves.
   */
  public void putInService(boolean inService) {
    this.inService = inService;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof Berth berth && id.equals(berth.id);
  }

  @Override
  public int hashCode() {
    return id.hashCode();
  }

  @Override
  public String toString() {
    return "Berth[id=%s, dockId=%s, number=%d, inService=%s]"
        .formatted(id, dockId, number, inService);
  }
}
