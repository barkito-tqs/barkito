package pt.ua.tqs.barkito.fleet.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import pt.ua.tqs.barkito.fleet.models.Boat;

public interface BoatRepository extends JpaRepository<Boat, UUID> {

  boolean existsByCode(String code);

  Optional<Boat> findByCode(String code);

  /** The operator's fleet list. */
  List<Boat> findAllByOrderByCodeAsc();

  /**
   * BR14: whether a boat other than {@code boatId}, and not on a trip, reports being moored in the
   * berth. Boats on a trip do not count, so that of two ending in one berth the first one wins.
   */
  @Query(
      """
      select count(boat) > 0 from Boat boat
      where boat.status.berthId = :berthId
        and boat.id <> :boatId
        and boat.state <> pt.ua.tqs.barkito.fleet.models.BoatState.IN_USE
      """)
  boolean existsMooredInBerthOutsideATrip(UUID berthId, UUID boatId);
}
