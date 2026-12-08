package pt.ua.tqs.barkito.fleet.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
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
}
