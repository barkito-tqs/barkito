package pt.ua.tqs.barkito.fleet.repository;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pt.ua.tqs.barkito.fleet.models.Berth;

public interface BerthRepository extends JpaRepository<Berth, UUID> {

  /** The berth, locked until the transaction ends, so that two trips cannot end in it at once. */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select berth from Berth berth where berth.id = :id")
  Optional<Berth> findLockedById(@Param("id") UUID id);

  /** The berths of a dock, ordered by number. */
  List<Berth> findByDockIdOrderByNumberAsc(UUID dockId);

  /**
   * BR14: the free berths of each dock, that is, berths in service that no boat is moored in. A
   * dock with no free berth is left out.
   */
  @Query(
      """
      select new pt.ua.tqs.barkito.fleet.repository.FreeBerthCount(berth.dockId, count(berth))
      from Berth berth
      where berth.inService = true
        and not exists (select 1 from Boat boat where boat.berthId = berth.id)
      group by berth.dockId
      """)
  List<FreeBerthCount> countFreeBerthsPerDock();

  /** BR14, BR19: the berths of the dock that can take a boat, in service and free, by number. */
  @Query(
      """
      select berth from Berth berth
      where berth.dockId = :dockId
        and berth.inService = true
        and not exists (select 1 from Boat boat where boat.berthId = berth.id)
      order by berth.number
      """)
  List<Berth> findFreeByDockId(@Param("dockId") UUID dockId);
}
