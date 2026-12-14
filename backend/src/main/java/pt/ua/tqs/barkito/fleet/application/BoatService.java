package pt.ua.tqs.barkito.fleet.application;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.resilience.annotation.Retryable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.tqs.barkito.fleet.models.Berth;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStateChanged;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatStatusRecorded;
import pt.ua.tqs.barkito.fleet.models.BoatTransitionRefusedException;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.models.Dock;
import pt.ua.tqs.barkito.fleet.models.RetirementReason;
import pt.ua.tqs.barkito.fleet.repository.BerthRepository;
import pt.ua.tqs.barkito.fleet.repository.BoatRepository;
import pt.ua.tqs.barkito.fleet.repository.DockRepository;

/**
 * Fleet use cases for the operator. Every change of a boat's state is published as a {@link
 * BoatStateChanged} event (Product Specification 4.3). Each use case is one transaction, and the
 * boat's version makes two writers of one boat collide instead of overwriting each other.
 */
@Service
@Transactional
public class BoatService {

  /**
   * How many times a telemetry reading that collides with another change of its boat is retried.
   */
  static final long READING_RETRIES = 2;

  /**
   * The pause before a colliding reading is tried again, in milliseconds. It is short because the
   * change it collided with has already committed.
   */
  static final long READING_RETRY_DELAY_MILLIS = 20;

  /**
   * Up to this many milliseconds are added to the pause, so that two retries do not collide again.
   */
  static final long READING_RETRY_JITTER_MILLIS = 10;

  /** The unique constraint on the boats' unlock codes (US-12). */
  static final String UNLOCK_CODE_CONSTRAINT = "boat_unlock_code_unique";

  /** How many random unlock codes a registration tries before giving up. */
  static final int UNLOCK_CODE_ATTEMPTS = 3;

  private final BoatRepository boats;
  private final DockRepository docks;
  private final BerthRepository berths;
  private final ApplicationEventPublisher events;

  public BoatService(
      BoatRepository boats,
      DockRepository docks,
      BerthRepository berths,
      ApplicationEventPublisher events) {
    this.boats = boats;
    this.docks = docks;
    this.berths = berths;
    this.events = events;
  }

  /**
   * US-03: registers a boat with a unique code, a type and an existing home dock. The boat starts
   * INACTIVE (lifecycle transition 1).
   */
  public Boat register(String code, BoatType type, UUID homeDockId) {
    String normalisedCode = code.trim().toUpperCase(Locale.ROOT);
    if (boats.existsByCode(normalisedCode)) {
      throw new DuplicateBoatCodeException(normalisedCode);
    }
    if (!docks.existsById(homeDockId)) {
      throw new DockNotFoundException(homeDockId);
    }
    for (int attempt = 1; ; attempt++) {
      try {
        return boats.saveAndFlush(Boat.register(normalisedCode, type, homeDockId));
      } catch (DataIntegrityViolationException e) {
        if (!violates(e, UNLOCK_CODE_CONSTRAINT) || attempt == UNLOCK_CODE_ATTEMPTS) {
          // Another request registered the code between the check and the insert.
          throw new DuplicateBoatCodeException(normalisedCode);
        }
        // The random unlock code was taken (US-12): the next attempt draws another.
      }
    }
  }

  /**
   * Whether the violated constraint is the one named. Hibernate reads the constraint name from the
   * database's error, so this does not depend on the wording or the language of its message.
   */
  private static boolean violates(DataIntegrityViolationException e, String constraint) {
    for (Throwable cause = e; cause != null; cause = cause.getCause()) {
      if (cause instanceof ConstraintViolationException violation) {
        return constraint.equals(violation.getConstraintName());
      }
    }
    return false;
  }

  /**
   * Records a telemetry reading for the boat with that code, returning the updated boat, or empty
   * (saving nothing) when no boat has the code. The code is normalised like in {@link #register}.
   *
   * <p>A reading that collides with another change of the boat is tried again, in a new
   * transaction, up to {@link #READING_RETRIES} times after a short pause; the last collision
   * escapes as a data access exception. Call it from outside a transaction, or the retries would
   * repeat inside the same, already failed one.
   */
  @Retryable(
      includes = OptimisticLockingFailureException.class,
      maxRetries = READING_RETRIES,
      delay = READING_RETRY_DELAY_MILLIS,
      jitter = READING_RETRY_JITTER_MILLIS)
  public Optional<Boat> recordStatus(String code, BoatStatus status) {
    String normalisedCode = code.trim().toUpperCase(Locale.ROOT);
    return boats
        .findByCode(normalisedCode)
        .map(
            boat -> {
              Boat saved = change(boat, b -> b.applyStatus(status));
              events.publishEvent(new BoatStatusRecorded(saved));
              return saved;
            });
  }

  /**
   * US-05: activates a boat in the berth the operator chose (BR19). The dock is locked until the
   * transaction ends, so that two boats cannot take its last place or one berth at once.
   */
  public Boat activate(UUID id, UUID berthId) {
    Boat boat = find(id);
    Berth berth = lockPlaceFor(id, berthId);
    return change(boat, b -> b.activate(berth));
  }

  /** US-05: deactivates a boat (BR19). */
  public Boat deactivate(UUID id) {
    return change(find(id), Boat::deactivate);
  }

  /** US-06: retires a boat for good, for a reason that fits its state (transitions 25 to 28). */
  public Boat retire(UUID id, RetirementReason reason) {
    return change(find(id), boat -> boat.retire(reason));
  }

  /**
   * US-10: reserves a boat (BR5). Of several simultaneous reservations of one boat, exactly one
   * succeeds (SLO4): the others find the boat changed and are told it is not bookable.
   */
  public Boat reserve(UUID id) {
    Boat boat = find(id);
    try {
      return change(boat, Boat::reserve);
    } catch (OptimisticLockingFailureException e) {
      throw new BoatTransitionRefusedException(
          "%s is not available to reserve; pick another boat.".formatted(boat.code()));
    }
  }

  /**
   * US-11: the reservation of a RESERVED boat was cancelled or expired, so the boat is AVAILABLE
   * again (lifecycle transition 6, BR8).
   */
  public Boat release(UUID id) {
    return change(find(id), Boat::release);
  }

  /** US-12: the boat whose QR code holds this unlock code. */
  @Transactional(readOnly = true)
  public Optional<Boat> findByUnlockCode(String unlockCode) {
    return boats.findByUnlockCode(unlockCode);
  }

  /**
   * US-12: an end user unlocks the boat (lifecycle transitions 7 and 8). Of several simultaneous
   * unlocks of one boat, exactly one succeeds: the others find the boat changed.
   */
  public Boat unlock(UUID id) {
    Boat boat = find(id);
    try {
      return change(boat, Boat::unlock);
    } catch (OptimisticLockingFailureException e) {
      throw new BoatTransitionRefusedException("This boat was just taken by someone else.");
    }
  }

  /** US-22: the Field Technician plugged in a CHARGE_REQUIRED boat (lifecycle transition 14). */
  public Boat pluggedInByTechnician(UUID id) {
    return change(find(id), Boat::pluggedInByTechnician);
  }

  /** US-22: the Field Technician repaired a REPAIR_REQUIRED boat (transition 19, BR20). */
  public Boat repaired(UUID id) {
    return change(find(id), Boat::repaired);
  }

  /**
   * US-25: the Field Technician moored a towed or brought back boat in the berth they chose
   * (transitions 23 and 24, BR20). The dock is locked until the transaction ends, so that two boats
   * cannot take its last place or one berth at once (BR14).
   */
  public Boat moored(UUID id, UUID berthId) {
    Boat boat = find(id);
    Berth berth = lockPlaceFor(id, berthId);
    return change(boat, b -> b.moored(berth));
  }

  /** US-13: the trip of an IN_USE boat ended at a dock (lifecycle transitions 9 to 13, BR20). */
  public Boat endTrip(UUID id, UUID berthId, boolean problemReported) {
    return change(find(id), boat -> boat.endTrip(berthId, problemReported));
  }

  /** BR15: an IN_USE boat left stationary outside a dock is abandoned (lifecycle transition 20). */
  public Boat abandon(UUID id) {
    return change(find(id), Boat::abandon);
  }

  /**
   * BR14, BR19: the berth, with its dock locked, once no other boat is moored in it and the dock
   * takes one more boat. A berth out of service is left to the boat, which refuses it whatever the
   * berth limit.
   */
  private Berth lockPlaceFor(UUID boatId, UUID berthId) {
    Berth berth = berths.findById(berthId).orElseThrow(() -> new BerthNotFoundException(berthId));
    Dock dock =
        docks
            .findLockedById(berth.dockId())
            .orElseThrow(() -> new DockNotFoundException(berth.dockId()));
    if (boats.existsByBerthIdAndIdNot(berthId, boatId)) {
      throw new BoatTransitionRefusedException(
          "Berth %d already has another boat moored in it.".formatted(berth.number()));
    }
    if (berth.inService() && isDockFullForBoat(dock, boatId)) {
      throw new BoatTransitionRefusedException(
          "%s is full: it takes no more boats.".formatted(dock.name()));
    }
    return berth;
  }

  /**
   * Applies the action to the boat, stores it and, when its state changed, publishes the change.
   * Listeners run before this returns, inside the transaction.
   */
  private Boat change(Boat boat, Consumer<Boat> action) {
    BoatState before = boat.state();
    action.accept(boat);
    Boat saved = boats.saveAndFlush(boat);
    if (saved.state() != before) {
      events.publishEvent(new BoatStateChanged(saved, before));
    }
    return saved;
  }

  private Boat find(UUID id) {
    return boats.findById(id).orElseThrow(() -> new BoatNotFoundException(id));
  }

  /** BR14: whether another boat is moored in the berth. */
  @Transactional(readOnly = true)
  public boolean isBerthTakenByAnotherBoat(UUID berthId, UUID boatId) {
    return boats.existsByBerthIdAndIdNot(berthId, boatId);
  }

  /**
   * BR14: whether the dock is at its berth limit (US-27) for this boat. It never is for a boat
   * already moored there, which adds none. Pass the dock locked, so that the answer holds until the
   * transaction ends.
   */
  @Transactional(readOnly = true)
  public boolean isDockFullForBoat(Dock dock, UUID boatId) {
    return boats.countOthersMooredAtDock(dock.id(), boatId) >= dock.berthLimit()
        && !isMooredAt(dock, boatId);
  }

  private boolean isMooredAt(Dock dock, UUID boatId) {
    return boats
        .findById(boatId)
        .flatMap(Boat::berthId)
        .flatMap(berths::findById)
        .filter(berth -> berth.dockId().equals(dock.id()))
        .isPresent();
  }

  @Transactional(readOnly = true)
  public Optional<Boat> findById(UUID id) {
    return boats.findById(id);
  }

  /** US-29: the boats with these ids, read at once; an unknown id is left out. */
  @Transactional(readOnly = true)
  public List<Boat> findAllById(Collection<UUID> ids) {
    return boats.findAllById(ids);
  }

  /** The operator's fleet list. */
  @Transactional(readOnly = true)
  public List<Boat> findAll() {
    return boats.findAllByOrderByCodeAsc();
  }
}
