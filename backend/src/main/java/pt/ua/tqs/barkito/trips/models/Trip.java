package pt.ua.tqs.barkito.trips.models;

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
import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.models.Position;

/**
 * The use of a boat from unlock to its end. The customer is the subject of their token. The end,
 * the berth it ended in and the price in cents are null while the trip is IN_PROGRESS (US-13). A
 * trip unlocked from a reservation keeps it, so its hold fee is added to the price (US-18, BR8). A
 * trip keeps the maximum duration it started with (BR12), when the end user was warned of it, and
 * the breakdown of its price once it ends. {@code version} makes a stale copy refuse to overwrite a
 * newer one, so a trip ends once.
 */
@Entity
@Table(name = "trip")
public class Trip {

  /** BR4: every trip carries its driver. */
  public static final int MIN_PASSENGERS = 1;

  /** BR12: how long before the maximum the end user gets the first warning. */
  public static final Duration WARNING_BEFORE_MAX = Duration.ofMinutes(10);

  /** BR7: at this battery or less the end user is warned. */
  public static final int LOW_BATTERY_PERCENT = 20;

  /** BR7: at this battery or less the operators are alerted. */
  public static final int CRITICAL_BATTERY_PERCENT = 10;

  /** BR15: readings within this many metres of the anchor count as the boat still being stopped. */
  public static final int STATIONARY_RADIUS_METRES = 10;

  /** BR15: how long a boat is stationary before the end user is warned. */
  public static final Duration ABANDON_WARNING_AFTER = Duration.ofMinutes(5);

  /** BR15: how long a boat is stationary before the trip ends as abandoned. */
  public static final Duration ABANDONED_AFTER = Duration.ofMinutes(10);

  @Id private UUID id;

  @Column(name = "customer_id", nullable = false)
  private String customerId;

  @Column(name = "boat_id", nullable = false)
  private UUID boatId;

  @Column(name = "reservation_id")
  private UUID reservationId;

  @Enumerated(EnumType.STRING)
  @Column(name = "boat_type", nullable = false)
  private BoatType boatType;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private TripStatus status;

  @Column(name = "started_at", nullable = false)
  private Instant startedAt;

  @Column(name = "ended_at")
  private Instant endedAt;

  @Column(name = "end_berth_id")
  private UUID endBerthId;

  @Column(name = "price_cents")
  private Integer priceCents;

  @Column(name = "max_minutes", nullable = false)
  private int maxMinutes;

  /** BR4: the people on board, driver included, at most the capacity of the boat type. */
  @Column(nullable = false)
  private int passengers;

  @Column(name = "warned_approaching_at")
  private Instant warnedApproachingAt;

  @Column(name = "warned_limit_at")
  private Instant warnedLimitAt;

  @Column(name = "unlock_cents")
  private Integer unlockCents;

  @Column(name = "normal_minutes")
  private Integer normalMinutes;

  @Column(name = "minutes_cents")
  private Integer minutesCents;

  @Column(name = "overtime_minutes")
  private Integer overtimeMinutes;

  @Column(name = "overtime_cents")
  private Integer overtimeCents;

  @Column(name = "hold_fee_cents")
  private Integer holdFeeCents;

  @Column(name = "low_battery_warned_at")
  private Instant lowBatteryWarnedAt;

  @Column(name = "operator_alerted_at")
  private Instant operatorAlertedAt;

  /** The dock of the berth the boat left when it was unlocked; null when it was not known. */
  @Column(name = "start_dock_id")
  private UUID startDockId;

  /** BR15: when the boat became stationary at its current anchor; null while it is moving. */
  @Column(name = "stationary_since")
  private Instant stationarySince;

  /** BR15: the anchor the boat is stationary at, mapped onto the two stationary columns. */
  @Embedded
  @AttributeOverrides({
    @AttributeOverride(name = "latitude", column = @Column(name = "stationary_latitude")),
    @AttributeOverride(name = "longitude", column = @Column(name = "stationary_longitude"))
  })
  private Position stationaryPosition;

  /** BR15: when the end user was warned of the stationary boat; null before that. */
  @Column(name = "abandon_warned_at")
  private Instant abandonWarnedAt;

  /** BR15: the recovery fee of an abandoned trip, 0 unless it ended outside a dock. */
  @Column(name = "recovery_fee_cents", nullable = false)
  private int recoveryFeeCents;

  @Version private Long version;

  protected Trip() {}

  private Trip(
      String customerId,
      UUID boatId,
      UUID reservationId,
      BoatType boatType,
      Instant startedAt,
      int maxMinutes,
      int passengers,
      UUID startDockId) {
    if (passengers < MIN_PASSENGERS) {
      throw new IllegalArgumentException("A trip carries at least its driver: " + passengers);
    }
    this.id = UUID.randomUUID();
    this.customerId = Objects.requireNonNull(customerId);
    this.boatId = Objects.requireNonNull(boatId);
    this.reservationId = reservationId;
    this.boatType = Objects.requireNonNull(boatType);
    this.status = TripStatus.IN_PROGRESS;
    this.startedAt = Objects.requireNonNull(startedAt);
    this.maxMinutes = maxMinutes;
    this.passengers = passengers;
    this.startDockId = startDockId;
  }

  /**
   * The same as {@link #start(String, UUID, BoatType, Instant, int, int, UUID)}, from an unknown
   * dock.
   */
  public static Trip start(
      String customerId,
      UUID boatId,
      BoatType boatType,
      Instant now,
      int maxMinutes,
      int passengers) {
    return start(customerId, boatId, boatType, now, maxMinutes, passengers, null);
  }

  /**
   * A trip that starts now, when the boat is unlocked (US-12), with a maximum of {@code maxMinutes}
   * before overtime (BR12), from the dock {@code startDockId} (US-29), or null when it is unknown.
   */
  public static Trip start(
      String customerId,
      UUID boatId,
      BoatType boatType,
      Instant now,
      int maxMinutes,
      int passengers,
      UUID startDockId) {
    return new Trip(customerId, boatId, null, boatType, now, maxMinutes, passengers, startDockId);
  }

  /**
   * A trip that starts now on the boat of {@code converted}, unlocked by its customer (US-18), with
   * a maximum of {@code maxMinutes} before overtime (BR12).
   */
  public static Trip start(Reservation converted, Instant now, int maxMinutes, int passengers) {
    return start(converted, now, maxMinutes, passengers, null);
  }

  /**
   * A trip that starts now on the boat of {@code converted}, unlocked by its customer (US-18), with
   * a maximum of {@code maxMinutes} before overtime (BR12), from the dock {@code startDockId}
   * (US-29), or null when it is unknown.
   */
  public static Trip start(
      Reservation converted, Instant now, int maxMinutes, int passengers, UUID startDockId) {
    if (converted.status() != ReservationStatus.CONVERTED) {
      throw new IllegalStateException(
          "Reservation %s is %s, not CONVERTED".formatted(converted.id(), converted.status()));
    }
    return new Trip(
        converted.customerId(),
        converted.boatId(),
        converted.id(),
        converted.boatType(),
        now,
        maxMinutes,
        passengers,
        startDockId);
  }

  /**
   * US-13: the trip ends in a berth now, and is charged its price (BR11), its overtime (BR12) and
   * the hold fee of its reservation (BR8), {@link TripPrice#NO_HOLD_FEE} without one. The trip
   * keeps the breakdown of the price.
   */
  public void end(UUID berthId, Instant now, int holdFeeCents) {
    if (status != TripStatus.IN_PROGRESS) {
      throw new IllegalStateException("Trip " + id + " has already ended");
    }
    this.status = TripStatus.ENDED;
    this.endedAt = Objects.requireNonNull(now);
    this.endBerthId = Objects.requireNonNull(berthId);
    applyPrice(now, holdFeeCents, TripPrice.NO_RECOVERY_FEE);
  }

  /**
   * BR16: the trip ends now on the canal, with no berth; same price as {@link #end(UUID, Instant,
   * int)} (BR11, BR12, BR8).
   */
  public void endOnTheCanal(Instant now, int holdFeeCents) {
    if (status != TripStatus.IN_PROGRESS) {
      throw new IllegalStateException("Trip " + id + " has already ended");
    }
    this.status = TripStatus.ENDED;
    this.endedAt = Objects.requireNonNull(now);
    applyPrice(now, holdFeeCents, TripPrice.NO_RECOVERY_FEE);
  }

  /**
   * BR11, BR12, BR8, BR15: records the breakdown of the price of a trip that ended at {@code now},
   * including the recovery fee of an abandoned trip.
   */
  private void applyPrice(Instant now, int holdFeeCents, int recoveryFeeCents) {
    TripPrice price =
        TripPrice.of(boatType, Duration.between(startedAt, now), maxMinutes, holdFeeCents)
            .withRecoveryFee(recoveryFeeCents);
    this.unlockCents = price.unlockCents();
    this.normalMinutes = price.normalMinutes();
    this.minutesCents = price.minutesCents();
    this.overtimeMinutes = price.overtimeMinutes();
    this.overtimeCents = price.overtimeCents();
    this.holdFeeCents = price.holdFeeCents();
    this.recoveryFeeCents = price.recoveryFeeCents();
    this.priceCents = price.totalCents();
  }

  /**
   * BR12: the warning the end user is owed now, if any: {@link OvertimeWarning#LIMIT_REACHED} once
   * the trip reaches its maximum, otherwise {@link OvertimeWarning#APPROACHING} once it is {@link
   * #WARNING_BEFORE_MAX} from it. Each is owed once, and an ended trip owes none.
   */
  public Optional<OvertimeWarning> dueWarning(Instant now) {
    if (status != TripStatus.IN_PROGRESS) {
      return Optional.empty();
    }
    Duration elapsed = Duration.between(startedAt, now);
    Duration max = Duration.ofMinutes(maxMinutes);
    if (elapsed.compareTo(max) >= 0) {
      return warnedLimitAt == null ? Optional.of(OvertimeWarning.LIMIT_REACHED) : Optional.empty();
    }
    if (elapsed.compareTo(max.minus(WARNING_BEFORE_MAX)) >= 0 && warnedApproachingAt == null) {
      return Optional.of(OvertimeWarning.APPROACHING);
    }
    return Optional.empty();
  }

  /**
   * Records that the end user was sent {@code warning} now. The limit warning also stands for the
   * earlier one, so a check that comes late does not send both.
   */
  public void warn(OvertimeWarning warning, Instant now) {
    Objects.requireNonNull(now);
    if (warning == OvertimeWarning.LIMIT_REACHED) {
      this.warnedLimitAt = now;
    }
    if (warnedApproachingAt == null) {
      this.warnedApproachingAt = now;
    }
  }

  /**
   * BR7: the battery alerts this trip owes at {@code batteryPercent}: the end user's at {@link
   * #LOW_BATTERY_PERCENT} or less; the operators' at {@link #CRITICAL_BATTERY_PERCENT} or less, or
   * already at {@link #LOW_BATTERY_PERCENT} when {@code noFreeBerth}, since the user has nowhere to
   * end the trip. Each is owed once per trip, and an ended trip owes none.
   */
  public Set<BatteryAlert> dueBatteryAlerts(int batteryPercent, boolean noFreeBerth) {
    if (status != TripStatus.IN_PROGRESS || batteryPercent > LOW_BATTERY_PERCENT) {
      return Set.of();
    }
    Set<BatteryAlert> due = EnumSet.noneOf(BatteryAlert.class);
    if (lowBatteryWarnedAt == null) {
      due.add(BatteryAlert.USER);
    }
    if (operatorAlertedAt == null && (batteryPercent <= CRITICAL_BATTERY_PERCENT || noFreeBerth)) {
      due.add(BatteryAlert.OPERATOR);
    }
    return Set.copyOf(due);
  }

  /** Records that {@code alerts} were sent now, so they are not owed again on this trip. */
  public void markBatteryAlerts(Set<BatteryAlert> alerts, Instant now) {
    Objects.requireNonNull(now);
    if (alerts.contains(BatteryAlert.USER)) {
      this.lowBatteryWarnedAt = now;
    }
    if (alerts.contains(BatteryAlert.OPERATOR)) {
      this.operatorAlertedAt = now;
    }
  }

  /**
   * BR15: follows the boat's position. A reading with no position changes nothing, and neither does
   * one once the trip has ended. The first position, and any position more than {@link
   * #STATIONARY_RADIUS_METRES} from the anchor, starts a new stop: it becomes the anchor, the stop
   * time becomes {@code now}, and an earlier abandonment warning is forgotten so a new stop is
   * warned again.
   */
  public void trackPosition(Position position, Instant now) {
    if (status != TripStatus.IN_PROGRESS || position == null) {
      return;
    }
    if (stationaryPosition == null
        || position.distanceInMetresTo(stationaryPosition) > STATIONARY_RADIUS_METRES) {
      this.stationaryPosition = position;
      this.stationarySince = now;
      this.abandonWarnedAt = null;
    }
  }

  /** BR15: when the boat became stationary at its current anchor, empty while it is moving. */
  public Optional<Instant> stationarySince() {
    return Optional.ofNullable(stationarySince);
  }

  /**
   * BR15: what a stationary trip owes now: {@link Abandonment#WARNING} once it has been still for
   * {@link #ABANDON_WARNING_AFTER} and the end user was not warned yet, or {@link Abandonment#END}
   * once it has been still for {@link #ABANDONED_AFTER}. Empty while the trip is not in progress,
   * has no stop time, or owes nothing now.
   */
  public Optional<Abandonment> dueAbandonment(Instant now) {
    if (status != TripStatus.IN_PROGRESS || stationarySince == null) {
      return Optional.empty();
    }
    Duration stillFor = Duration.between(stationarySince, now);
    if (stillFor.compareTo(ABANDONED_AFTER) >= 0) {
      return Optional.of(Abandonment.END);
    }
    if (stillFor.compareTo(ABANDON_WARNING_AFTER) >= 0 && abandonWarnedAt == null) {
      return Optional.of(Abandonment.WARNING);
    }
    return Optional.empty();
  }

  /** BR15: records that the end user was warned of the stationary boat now. */
  public void warnAbandonment(Instant now) {
    this.abandonWarnedAt = Objects.requireNonNull(now);
  }

  /**
   * BR15: ends the trip now that its boat was abandoned, charged until the moment it stopped
   * ({@code stationarySince}) plus the recovery fee of its boat type. {@code berthIdOrNull} is null
   * outside a dock, where the boat is recovered. The trip must be in progress and have a stop time.
   */
  public void endAbandoned(UUID berthIdOrNull, int holdFeeCents, int recoveryFeeCents) {
    if (status != TripStatus.IN_PROGRESS || stationarySince == null) {
      throw new IllegalStateException(
          "Trip %s must be in progress with a stop time to end abandoned".formatted(id));
    }
    this.status = TripStatus.ENDED;
    this.endedAt = stationarySince;
    this.endBerthId = berthIdOrNull;
    applyPrice(stationarySince, holdFeeCents, recoveryFeeCents);
  }

  public UUID id() {
    return id;
  }

  public String customerId() {
    return customerId;
  }

  public UUID boatId() {
    return boatId;
  }

  /** The reservation the trip started from, empty for a trip unlocked without one. */
  public Optional<UUID> reservationId() {
    return Optional.ofNullable(reservationId);
  }

  public BoatType boatType() {
    return boatType;
  }

  public TripStatus status() {
    return status;
  }

  public Instant startedAt() {
    return startedAt;
  }

  public Instant endedAt() {
    return endedAt;
  }

  /** US-29: the dock the trip started from, empty when it was not known. */
  public Optional<UUID> startDockId() {
    return Optional.ofNullable(startDockId);
  }

  public UUID endBerthId() {
    return endBerthId;
  }

  public Integer priceCents() {
    return priceCents;
  }

  /** BR12: the minutes the trip lasts before overtime. */
  public int passengers() {
    return passengers;
  }

  public int maxMinutes() {
    return maxMinutes;
  }

  /** The breakdown of the price, empty while the trip is in progress or ended before BR12. */
  public Optional<TripPrice> price() {
    if (unlockCents == null) {
      return Optional.empty();
    }
    return Optional.of(
        new TripPrice(
            unlockCents,
            normalMinutes,
            minutesCents,
            overtimeMinutes,
            overtimeCents,
            holdFeeCents,
            recoveryFeeCents));
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof Trip trip && id.equals(trip.id);
  }

  @Override
  public int hashCode() {
    return id.hashCode();
  }
}
