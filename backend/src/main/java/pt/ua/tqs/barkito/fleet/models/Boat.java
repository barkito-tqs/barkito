package pt.ua.tqs.barkito.fleet.models;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.AttributeOverrides;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.security.SecureRandom;
import java.util.EnumSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * A boat of the fleet, identified by the code painted on its hull. The lifecycle actions change the
 * boat itself; {@code version} makes a stale copy refuse to overwrite a newer one.
 */
@Entity
@Table(name = "boat")
public class Boat {

  /** Business rule BR5: the minimum battery level for a boat to be bookable. */
  public static final int MIN_BOOKABLE_BATTERY_PERCENT = 30;

  /** Business rule BR16: the battery level at which a boat's trip ends outside a dock. */
  public static final int EMPTY_BATTERY_PERCENT = 0;

  private static final SecureRandom RANDOM = new SecureRandom();

  /**
   * Lifecycle transitions 25 to 28 (US-06): the states a boat can be retired from, each with the
   * reasons that fit it. An INACTIVE boat is retired for any reason.
   */
  public static final Map<BoatState, Set<RetirementReason>> RETIREMENT_REASONS =
      Map.of(
          BoatState.INACTIVE, EnumSet.allOf(RetirementReason.class),
          BoatState.REPAIR_REQUIRED, EnumSet.of(RetirementReason.IRREPARABLE),
          BoatState.TOW_REQUIRED, EnumSet.of(RetirementReason.LOST, RetirementReason.SUNK),
          BoatState.RETURN_REQUIRED, EnumSet.of(RetirementReason.LOST, RetirementReason.STOLEN));

  @Id private UUID id;

  @Column(nullable = false, unique = true)
  private String code;

  /** US-12: printed below the boat's QR code, which holds it too; never sent to end users. */
  @Column(name = "unlock_code", nullable = false, unique = true)
  private String unlockCode;

  @Enumerated(EnumType.STRING)
  @Column(name = "type_code", nullable = false)
  private BoatType type;

  @Column(name = "home_dock_id", nullable = false)
  private UUID homeDockId;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private BoatState state;

  @Embedded
  @AttributeOverrides({
    @AttributeOverride(name = "batteryPercent", column = @Column(name = "battery_level")),
    @AttributeOverride(name = "dockId", column = @Column(name = "dock_id")),
    @AttributeOverride(name = "position.latitude", column = @Column(name = "latitude")),
    @AttributeOverride(name = "position.longitude", column = @Column(name = "longitude")),
    @AttributeOverride(name = "locked", column = @Column(name = "locked")),
    @AttributeOverride(name = "pluggedIn", column = @Column(name = "plugged_in")),
    @AttributeOverride(
        name = "faults",
        column = @Column(name = "faults", columnDefinition = "text[]"))
  })
  private BoatStatus status;

  /**
   * The berth a person chose for the boat: the end user when a trip ends, the operator when the
   * boat is activated. Telemetry reports only the dock. Null while the boat is not moored.
   */
  @Column(name = "berth_id")
  private UUID berthId;

  /** US-06: why the boat was retired; null unless it is RETIRED. */
  @Enumerated(EnumType.STRING)
  @Column(name = "retirement_reason")
  private RetirementReason retirementReason;

  @Version private Long version;

  protected Boat() {}

  public Boat(
      UUID id,
      String code,
      BoatType type,
      UUID homeDockId,
      BoatState state,
      BoatStatus status,
      String unlockCode) {
    if (!UnlockCode.isValid(unlockCode)) {
      throw new IllegalArgumentException("Not an unlock code: " + unlockCode);
    }
    this.id = Objects.requireNonNull(id);
    this.code = Objects.requireNonNull(code);
    this.unlockCode = unlockCode;
    this.type = Objects.requireNonNull(type);
    this.homeDockId = Objects.requireNonNull(homeDockId);
    this.state = Objects.requireNonNull(state);
    this.status = status;
  }

  /**
   * Lifecycle transition 1: a newly registered boat starts INACTIVE until the operator activates
   * it.
   */
  public static Boat register(String code, BoatType type, UUID homeDockId) {
    return new Boat(
        UUID.randomUUID(), code, type, homeDockId, BoatState.INACTIVE, null, newUnlockCode());
  }

  /**
   * Rebuilds a boat in a known state, for persistence and tests; the status is null until the first
   * reading.
   */
  public static Boat restore(
      UUID id, String code, BoatType type, UUID homeDockId, BoatState state, BoatStatus status) {
    return new Boat(id, code, type, homeDockId, state, status, newUnlockCode());
  }

  /** Rebuilds a boat in a known state with a known unlock code, for persistence and tests. */
  public static Boat restore(
      UUID id,
      String code,
      BoatType type,
      UUID homeDockId,
      BoatState state,
      BoatStatus status,
      String unlockCode) {
    return new Boat(id, code, type, homeDockId, state, status, unlockCode);
  }

  private static String newUnlockCode() {
    return UnlockCode.random(RANDOM);
  }

  /**
   * Stores a telemetry reading and applies the lifecycle transitions it triggers.
   *
   * <p>Transition 15: a CHARGING boat whose battery reaches {@link #MIN_BOOKABLE_BATTERY_PERCENT}
   * becomes AVAILABLE. Transitions 16, 17 and 18: a fault on an AVAILABLE, RESERVED or CHARGING
   * boat makes it REPAIR_REQUIRED, and the fault wins when both happen in one reading. A RESERVED
   * boat's reservation is then cancelled with no fee by the trips module (BR10). Transition 21
   * (BR16): an IN_USE boat whose battery reaches {@link #EMPTY_BATTERY_PERCENT} or that reports a
   * fault outside a dock becomes TOW_REQUIRED; at a dock it keeps IN_USE, and the user ends the
   * trip there. Transition 22 (BR16): a RETURN_REQUIRED boat whose battery reaches {@link
   * #EMPTY_BATTERY_PERCENT} becomes TOW_REQUIRED. A TOW_REQUIRED boat stays TOW_REQUIRED. Any other
   * state is kept and only the reading is stored.
   */
  public void applyStatus(BoatStatus newStatus) {
    Objects.requireNonNull(newStatus);
    this.state = nextState(newStatus);
    this.status = newStatus;
  }

  /**
   * Lifecycle transition 2: the operator puts an INACTIVE boat into service in the berth they
   * chose. BR19: the latest reading must show it at a dock and plugged in, and the berth must be in
   * service at that dock (whether another boat is in it is checked by the caller, which can see the
   * other boats). The boat becomes CHARGING and, like every boat that arrives plugged in, leaves
   * for AVAILABLE as soon as its battery is at {@link #MIN_BOOKABLE_BATTERY_PERCENT}.
   */
  public void activate(Berth berth) {
    if (state != BoatState.INACTIVE) {
      throw new BoatTransitionRefusedException(
          "%s is %s; only an INACTIVE boat can be activated.".formatted(code, state));
    }
    if (status == null || status.dockId() == null || !status.pluggedIn()) {
      throw new BoatTransitionRefusedException(
          "%s must be at a dock and plugged in before it is activated.".formatted(code));
    }
    if (!berth.dockId().equals(status.dockId())) {
      throw new BoatTransitionRefusedException(
          "Berth %d is at another dock than %s.".formatted(berth.number(), code));
    }
    if (!berth.inService()) {
      throw new BoatTransitionRefusedException(
          "Berth %d is out of service.".formatted(berth.number()));
    }
    this.state = BoatState.CHARGING;
    this.berthId = berth.id();
    applyStatus(status);
  }

  /**
   * Lifecycle transitions 3 and 4: the operator takes an AVAILABLE or CHARGING boat out of service.
   * BR19: a boat that is RESERVED or IN_USE belongs to a user and is not deactivated.
   */
  public void deactivate() {
    if (state != BoatState.AVAILABLE && state != BoatState.CHARGING) {
      throw new BoatTransitionRefusedException(
          "%s is %s; only an AVAILABLE or CHARGING boat can be deactivated."
              .formatted(code, state));
    }
    this.state = BoatState.INACTIVE;
  }

  /**
   * Lifecycle transition 5: an end user reserves a boat (US-10). BR5: only a {@linkplain
   * #isBookable() bookable} boat is reserved.
   */
  public void reserve() {
    if (!isBookable()) {
      throw new BoatTransitionRefusedException(
          "%s is not available to reserve; pick another boat.".formatted(code));
    }
    this.state = BoatState.RESERVED;
  }

  /**
   * Lifecycle transitions 7 and 8: an end user unlocks the boat at the start of a trip (US-12),
   * either the RESERVED boat they reserved or, without a reservation, a {@linkplain #isBookable()
   * bookable} boat (BR5). Whose reservation it is, is checked by the caller. The boat leaves the
   * dock, so the berth it was moored in is free for other boats (BR14); it is moored again in the
   * berth its trip ends in.
   */
  public void unlock() {
    if (state != BoatState.RESERVED && !isBookable()) {
      throw new BoatTransitionRefusedException(
          "%s is %s; only a RESERVED boat or an AVAILABLE boat with at least %d %% battery is unlocked."
              .formatted(code, state, MIN_BOOKABLE_BATTERY_PERCENT));
    }
    this.state = BoatState.IN_USE;
    this.berthId = null;
  }

  /**
   * Lifecycle transition 6: the reservation of a RESERVED boat was cancelled or expired (BR8), so
   * the boat is AVAILABLE again.
   */
  public void release() {
    if (state != BoatState.RESERVED) {
      throw new BoatTransitionRefusedException(
          "%s is %s; only a RESERVED boat is released.".formatted(code, state));
    }
    this.state = BoatState.AVAILABLE;
  }

  /**
   * Lifecycle transition 14: the Field Technician plugs a CHARGE_REQUIRED boat into its berth's
   * charger (US-22). The latest reading must show it plugged in. The boat becomes CHARGING and
   * leaves for AVAILABLE as soon as its battery is at {@link #MIN_BOOKABLE_BATTERY_PERCENT}.
   */
  public void pluggedInByTechnician() {
    if (state != BoatState.CHARGE_REQUIRED) {
      throw new BoatTransitionRefusedException(
          "%s is %s; only a CHARGE_REQUIRED boat is plugged in by a technician."
              .formatted(code, state));
    }
    if (status == null || !status.pluggedIn()) {
      throw new BoatTransitionRefusedException(
          "%s does not report being plugged in yet.".formatted(code));
    }
    this.state = BoatState.CHARGING;
    applyStatus(status);
  }

  /**
   * Lifecycle transition 19: the Field Technician has repaired a REPAIR_REQUIRED boat (US-22). BR20
   * decides its state from the latest reading: a fault keeps it waiting for a repair, so the repair
   * is refused; plugged in, it becomes CHARGING (AVAILABLE at {@link
   * #MIN_BOOKABLE_BATTERY_PERCENT}); not plugged in, AVAILABLE at that battery level and
   * CHARGE_REQUIRED below it.
   */
  public void repaired() {
    if (state != BoatState.REPAIR_REQUIRED) {
      throw new BoatTransitionRefusedException(
          "%s is %s; only a REPAIR_REQUIRED boat can be repaired.".formatted(code, state));
    }
    if (status == null) {
      throw new BoatTransitionRefusedException(
          "%s has not reported telemetry, so its state after the repair is unknown."
              .formatted(code));
    }
    if (status.hasFault()) {
      throw new BoatTransitionRefusedException(
          "%s still reports a fault: %s.".formatted(code, String.join(", ", status.faults())));
    }
    followChargerAndBattery();
  }

  /**
   * Lifecycle transitions 23 and 24 (US-25): the Field Technician brought a RETURN_REQUIRED boat
   * back, or towed a TOW_REQUIRED boat, to a dock and moored it in a berth of that dock, in service
   * (whether another boat is in it is checked by the caller, which can see the other boats). BR20:
   * a fault makes it REPAIR_REQUIRED; otherwise the charger and the battery decide, as after a
   * repair.
   */
  public void moored(Berth berth) {
    if (state != BoatState.TOW_REQUIRED && state != BoatState.RETURN_REQUIRED) {
      throw new BoatTransitionRefusedException(
          "%s is %s; only a TOW_REQUIRED or RETURN_REQUIRED boat is moored by a technician."
              .formatted(code, state));
    }
    if (status == null || status.dockId() == null) {
      throw new BoatTransitionRefusedException(
          "%s does not report being at a dock yet.".formatted(code));
    }
    if (!berth.dockId().equals(status.dockId())) {
      throw new BoatTransitionRefusedException(
          "Berth %d is at another dock than %s.".formatted(berth.number(), code));
    }
    if (!berth.inService()) {
      throw new BoatTransitionRefusedException(
          "Berth %d is out of service.".formatted(berth.number()));
    }
    this.berthId = berth.id();
    if (status.hasFault()) {
      this.state = BoatState.REPAIR_REQUIRED;
      return;
    }
    followChargerAndBattery();
  }

  /**
   * Lifecycle transitions 25 to 28 (US-06): the operator retires the boat for good, for a reason
   * that fits its state ({@link #RETIREMENT_REASONS}). A retired boat leaves its berth, and RETIRED
   * is final (transition 29): no action and no reading moves it again.
   */
  public void retire(RetirementReason reason) {
    Objects.requireNonNull(reason);
    Set<RetirementReason> fitting = RETIREMENT_REASONS.get(state);
    if (fitting == null) {
      throw new BoatTransitionRefusedException(
          ("%s is %s; only an INACTIVE, REPAIR_REQUIRED, TOW_REQUIRED or RETURN_REQUIRED boat can be"
                  + " retired.")
              .formatted(code, state));
    }
    if (!fitting.contains(reason)) {
      throw new BoatTransitionRefusedException(
          "%s is %s, so it cannot be retired as %s.".formatted(code, state, reason));
    }
    this.state = BoatState.RETIRED;
    this.retirementReason = reason;
    this.berthId = null;
  }

  /**
   * Lifecycle transitions 9 to 13: the trip of an IN_USE boat ended at a dock (US-13), moored in
   * the berth the end user chose (BR14 is checked by the caller). BR20: a fault or a problem the
   * end user reported makes it REPAIR_REQUIRED; otherwise the charger and the battery decide, as
   * after a repair.
   */
  public void endTrip(UUID berthId, boolean problemReported) {
    if (state != BoatState.IN_USE) {
      throw new BoatTransitionRefusedException(
          "%s is %s; only an IN_USE boat ends a trip.".formatted(code, state));
    }
    if (status == null) {
      throw new BoatTransitionRefusedException(
          "%s has not reported telemetry, so where its trip ends is unknown.".formatted(code));
    }
    this.berthId = Objects.requireNonNull(berthId);
    if (problemReported || status.hasFault()) {
      this.state = BoatState.REPAIR_REQUIRED;
      return;
    }
    followChargerAndBattery();
  }

  /**
   * Lifecycle transition 20 (BR15): an IN_USE boat left stationary for 10 minutes outside a dock is
   * abandoned, so a Field Technician brings it back. It leaves its berth (an IN_USE boat has none,
   * but a moored boat is cleared for safety) and waits RETURN_REQUIRED.
   */
  public void abandon() {
    if (state != BoatState.IN_USE) {
      throw new BoatTransitionRefusedException(
          "%s is %s; only an IN_USE boat is abandoned.".formatted(code, state));
    }
    this.state = BoatState.RETURN_REQUIRED;
    this.berthId = null;
  }

  /**
   * BR20 once faults are ruled out: plugged in, the boat becomes CHARGING (AVAILABLE at {@link
   * #MIN_BOOKABLE_BATTERY_PERCENT}); not plugged in, AVAILABLE at that battery level and
   * CHARGE_REQUIRED below it.
   */
  private void followChargerAndBattery() {
    if (status.pluggedIn()) {
      this.state = BoatState.CHARGING;
      applyStatus(status);
      return;
    }
    this.state =
        status.batteryPercent() >= MIN_BOOKABLE_BATTERY_PERCENT
            ? BoatState.AVAILABLE
            : BoatState.CHARGE_REQUIRED;
  }

  private BoatState nextState(BoatStatus newStatus) {
    // Lifecycle transition 21 (BR16): 0 % battery or any fault outside a dock ends the trip.
    if (state == BoatState.IN_USE
        && newStatus.dockId() == null
        && (newStatus.batteryPercent() == EMPTY_BATTERY_PERCENT || newStatus.hasFault())) {
      return BoatState.TOW_REQUIRED;
    }
    // Lifecycle transition 22 (BR16): the battery ran out while the boat waited to return.
    if (state == BoatState.RETURN_REQUIRED && newStatus.batteryPercent() == EMPTY_BATTERY_PERCENT) {
      return BoatState.TOW_REQUIRED;
    }
    boolean canFail =
        state == BoatState.AVAILABLE || state == BoatState.RESERVED || state == BoatState.CHARGING;
    if (canFail && newStatus.hasFault()) {
      return BoatState.REPAIR_REQUIRED;
    }
    if (state == BoatState.CHARGING && newStatus.batteryPercent() >= MIN_BOOKABLE_BATTERY_PERCENT) {
      return BoatState.AVAILABLE;
    }
    return state;
  }

  /**
   * BR5: a boat is shown to end users and can be booked only when it is AVAILABLE with at least
   * {@link #MIN_BOOKABLE_BATTERY_PERCENT} battery. A boat with no reading yet is not bookable.
   */
  public boolean isBookable() {
    return state == BoatState.AVAILABLE
        && status != null
        && status.batteryPercent() >= MIN_BOOKABLE_BATTERY_PERCENT;
  }

  public UUID id() {
    return id;
  }

  public String code() {
    return code;
  }

  public String unlockCode() {
    return unlockCode;
  }

  public BoatType type() {
    return type;
  }

  public UUID homeDockId() {
    return homeDockId;
  }

  public BoatState state() {
    return state;
  }

  public Optional<BoatStatus> status() {
    return Optional.ofNullable(status);
  }

  /** The berth the boat is moored in, empty while it is not moored. */
  public Optional<UUID> berthId() {
    return Optional.ofNullable(berthId);
  }

  /** US-06: why the boat was retired, empty unless it is RETIRED. */
  public Optional<RetirementReason> retirementReason() {
    return Optional.ofNullable(retirementReason);
  }

  /** The row version; null until the boat is stored for the first time. */
  public Long version() {
    return version;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof Boat boat && id.equals(boat.id);
  }

  @Override
  public int hashCode() {
    return id.hashCode();
  }

  @Override
  public String toString() {
    return "Boat[id=%s, code=%s, state=%s]".formatted(id, code, state);
  }
}
