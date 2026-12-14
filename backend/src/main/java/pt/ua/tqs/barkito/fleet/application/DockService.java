package pt.ua.tqs.barkito.fleet.application;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.tqs.barkito.fleet.models.Berth;
import pt.ua.tqs.barkito.fleet.models.Dock;
import pt.ua.tqs.barkito.fleet.models.InvalidBerthCountException;
import pt.ua.tqs.barkito.fleet.models.Position;
import pt.ua.tqs.barkito.fleet.repository.BerthRepository;
import pt.ua.tqs.barkito.fleet.repository.DockRepository;
import pt.ua.tqs.barkito.fleet.repository.FreeBerthCount;

/**
 * US-04: the operator registers docks and their berths. The database refuses a second dock with the
 * same name, and adding berths locks the dock row, so that two requests cannot take the same name
 * or the same berth numbers.
 */
@Service
@Transactional
public class DockService {

  private final DockRepository docks;
  private final BerthRepository berths;

  public DockService(DockRepository docks, BerthRepository berths) {
    this.docks = docks;
    this.berths = berths;
  }

  /**
   * Registers a dock with a unique name (ignoring case and surrounding spaces) and berths numbered
   * from 1, all in service.
   */
  public DockDetails register(String name, String district, Position position, int berthCount) {
    if (!Dock.allowsBerthCount(berthCount)) {
      throw InvalidBerthCountException.outOfRange(berthCount);
    }
    Dock dock = Dock.register(name, district, position, berthCount);
    if (docks.existsByNameIgnoreCase(dock.name())) {
      throw new DuplicateDockNameException(dock.name());
    }
    try {
      docks.saveAndFlush(dock);
    } catch (DataIntegrityViolationException e) {
      // Another request took the name between the check and the insert.
      throw new DuplicateDockNameException(dock.name());
    }
    return new DockDetails(dock, createBerths(dock, 1, berthCount));
  }

  /**
   * BRK-321: adds berths to a dock, numbered after its last one and in service, up to 10 in total.
   * The berth limit (US-27) rises by as many.
   */
  public DockDetails addBerths(UUID dockId, int count) {
    Dock dock = docks.findLockedById(dockId).orElseThrow(() -> new DockNotFoundException(dockId));
    if (count < Dock.MIN_BERTHS) {
      throw InvalidBerthCountException.nothingToAdd(count);
    }
    List<Berth> existing = berths.findByDockIdOrderByNumberAsc(dockId);
    if (!Dock.allowsBerthCount(existing.size() + count)) {
      throw InvalidBerthCountException.aboveMaximum(dock, existing.size(), count);
    }
    int next = existing.stream().mapToInt(Berth::number).max().orElse(0) + 1;
    List<Berth> all = new ArrayList<>(existing);
    all.addAll(createBerths(dock, next, count));
    dock.setBerthLimit(dock.berthLimit() + count, all.size());
    return new DockDetails(dock, all);
  }

  /**
   * US-41: puts a berth of the dock out of service, or back in service. The dock is locked until
   * the transaction ends, so a boat activated in the berth or a trip ending in it at the same time
   * sees the change. Putting it in the state it is already in changes nothing.
   */
  public DockDetails setBerthInService(UUID dockId, UUID berthId, boolean inService) {
    Dock dock = docks.findLockedById(dockId).orElseThrow(() -> new DockNotFoundException(dockId));
    Berth berth =
        berths
            .findById(berthId)
            .filter(found -> found.dockId().equals(dockId))
            .orElseThrow(() -> new BerthNotFoundException(berthId));
    berth.putInService(inService);
    berths.save(berth);
    return withBerths(dock);
  }

  private List<Berth> createBerths(Dock dock, int firstNumber, int count) {
    List<Berth> created = new ArrayList<>();
    for (int number = firstNumber; number < firstNumber + count; number++) {
      created.add(berths.save(Berth.create(dock.id(), number)));
    }
    return created;
  }

  @Transactional(readOnly = true)
  public Optional<DockDetails> findById(UUID id) {
    return docks.findById(id).map(this::withBerths);
  }

  /** Every dock with its berths, ordered by name. */
  @Transactional(readOnly = true)
  public List<DockDetails> findAll() {
    return docks.findAllByOrderByNameAsc().stream().map(this::withBerths).toList();
  }

  /** BR14: every dock, ordered by name, with how many boats it can still take. */
  @Transactional(readOnly = true)
  public List<DockFreeBerths> freeBerthsPerDock() {
    Map<UUID, Long> free =
        berths.countFreeBerthsPerDock().stream()
            .collect(Collectors.toMap(FreeBerthCount::dockId, FreeBerthCount::freeBerths));
    return docks.findAllByOrderByNameAsc().stream()
        .map(dock -> new DockFreeBerths(dock, free.getOrDefault(dock.id(), 0L)))
        .toList();
  }

  /** BR14: the dock nearest to {@code from} that has a free berth, if any has one. */
  @Transactional(readOnly = true)
  public Optional<NearestDock> nearestDockWithFreeBerth(Position from) {
    return nearest(from, freeBerthsPerDock().stream().filter(free -> free.freeBerths() > 0));
  }

  /** BR7: the dock nearest to {@code from}, with its free berths, even when it has none. */
  @Transactional(readOnly = true)
  public Optional<NearestDock> nearestDock(Position from) {
    return nearest(from, freeBerthsPerDock().stream());
  }

  private static Optional<NearestDock> nearest(Position from, Stream<DockFreeBerths> docks) {
    return docks
        .map(
            free ->
                new NearestDock(
                    free.dock(),
                    free.freeBerths(),
                    from.distanceInMetresTo(free.dock().position())))
        .min(Comparator.comparingDouble(NearestDock::distanceMetres));
  }

  /**
   * BR14, BR19: the berths of the dock that can take a boat now, in service and free, by number.
   */
  @Transactional(readOnly = true)
  public List<Berth> freeBerthsAt(UUID dockId) {
    return berths.findFreeByDockId(dockId);
  }

  /**
   * BR14: the dock a trip is ending at, with its berths, locked until the caller's transaction
   * ends, so that of two boats taking its last place the second sees the first one there. Call it
   * before anything else reads the dock in that transaction.
   */
  public Optional<DockDetails> lockDock(UUID dockId) {
    return docks.findLockedById(dockId).map(this::withBerths);
  }

  /** US-29: the dock a berth belongs to, empty for an unknown berth. */
  @Transactional(readOnly = true)
  public Optional<UUID> dockOfBerth(UUID berthId) {
    return berths.findById(berthId).map(Berth::dockId);
  }

  /** US-29: the dock of each of these berths, read at once; an unknown berth is left out. */
  @Transactional(readOnly = true)
  public Map<UUID, UUID> docksOfBerths(Collection<UUID> berthIds) {
    return berths.findAllById(berthIds).stream()
        .collect(Collectors.toMap(Berth::id, Berth::dockId));
  }

  /** US-29: the name of each of these docks, read at once; an unknown dock is left out. */
  @Transactional(readOnly = true)
  public Map<UUID, String> dockNames(Collection<UUID> dockIds) {
    return docks.findAllById(dockIds).stream().collect(Collectors.toMap(Dock::id, Dock::name));
  }

  private DockDetails withBerths(Dock dock) {
    return new DockDetails(dock, berths.findByDockIdOrderByNumberAsc(dock.id()));
  }
}
