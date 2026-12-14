package pt.ua.tqs.barkito.fleet.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pt.ua.tqs.barkito.fleet.models.Berth;

public interface BerthRepository extends JpaRepository<Berth, UUID> {

  /** The berths of a dock, ordered by number. */
  List<Berth> findByDockIdOrderByNumberAsc(UUID dockId);

  /**
   * BR14: the free berths of each dock, that is, berths in service that no boat is moored in, but
   * no more than the boats the dock still takes below its berth limit (US-27). A dock with no free
   * berth is left out.
   */
  @Query(
      """
      select new pt.ua.tqs.barkito.fleet.repository.FreeBerthCount(
        dock.id,
        least(
          count(berth),
          dock.berthLimit - (
            select count(moored) from Boat moored join Berth taken on taken.id = moored.berthId
            where taken.dockId = dock.id)))
      from Dock dock join Berth berth on berth.dockId = dock.id
      where berth.inService = true
        and not exists (select 1 from Boat boat where boat.berthId = berth.id)
        and dock.berthLimit > (
          select count(moored) from Boat moored join Berth taken on taken.id = moored.berthId
          where taken.dockId = dock.id)
      group by dock.id, dock.berthLimit
      """)
  List<FreeBerthCount> countFreeBerthsPerDock();

  /**
   * BR14, BR19: the berths of the dock that can take a boat, in service and free, by number; none
   * when the dock is at its berth limit (US-27).
   */
  @Query(
      """
      select berth from Berth berth
      where berth.dockId = :dockId
        and berth.inService = true
        and not exists (select 1 from Boat boat where boat.berthId = berth.id)
        and (select dock.berthLimit from Dock dock where dock.id = :dockId) > (
          select count(moored) from Boat moored join Berth taken on taken.id = moored.berthId
          where taken.dockId = :dockId)
      order by berth.number
      """)
  List<Berth> findFreeByDockId(@Param("dockId") UUID dockId);
}
