package pt.ua.tqs.barkito.fleet.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pt.ua.tqs.barkito.fleet.models.Boat;

public interface BoatRepository extends JpaRepository<Boat, UUID> {

  boolean existsByCode(String code);

  Optional<Boat> findByCode(String code);

  /** US-12: the boat whose QR code holds this unlock code. */
  Optional<Boat> findByUnlockCode(String unlockCode);

  /** The operator's fleet list. */
  List<Boat> findAllByOrderByCodeAsc();

  /** BR14, BR19: whether a boat other than {@code boatId} is moored in the berth. */
  boolean existsByBerthIdAndIdNot(UUID berthId, UUID boatId);

  /** BR14: how many boats are moored at the dock, in any state. */
  @Query(
      """
      select count(boat) from Boat boat join Berth berth on berth.id = boat.berthId
      where berth.dockId = :dockId
      """)
  long countMooredAtDock(@Param("dockId") UUID dockId);

  /** BR14: how many boats other than {@code boatId} are moored at the dock, in any state. */
  @Query(
      """
      select count(boat) from Boat boat join Berth berth on berth.id = boat.berthId
      where berth.dockId = :dockId and boat.id <> :boatId
      """)
  long countOthersMooredAtDock(@Param("dockId") UUID dockId, @Param("boatId") UUID boatId);
}
