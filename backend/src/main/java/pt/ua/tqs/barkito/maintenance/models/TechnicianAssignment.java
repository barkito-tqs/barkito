package pt.ua.tqs.barkito.maintenance.models;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.ToDoubleFunction;
import pt.ua.tqs.barkito.fleet.models.Position;

/**
 * BR17: picks the Field Technician for a new ticket. The ticket goes to the technician in charge of
 * the boat's dock or, when the dock has none or the boat is outside a dock, to the technician whose
 * assigned dock is nearest. A technician already at the maximum of open tickets is skipped, and the
 * ticket goes to the technician with the fewest open tickets, the nearest one on a tie.
 *
 * @param technicians every Field Technician
 * @param openTickets the number of open tickets of each technician; a missing one has none
 * @param dockPositions the position of every dock
 * @param maxOpenTickets the maximum of open tickets per technician, set by the operator
 */
public record TechnicianAssignment(
    List<FieldTechnician> technicians,
    Map<UUID, Long> openTickets,
    Map<UUID, Position> dockPositions,
    int maxOpenTickets) {

  public TechnicianAssignment {
    technicians = List.copyOf(technicians);
    openTickets = Map.copyOf(openTickets);
    dockPositions = Map.copyOf(dockPositions);
  }

  /**
   * The technician for a ticket on a boat moored at {@code dockId} (null when outside a dock) and
   * located at {@code boatPosition} (null when unknown), or empty when there is no technician.
   */
  public Optional<FieldTechnician> choose(UUID dockId, Position boatPosition) {
    ToDoubleFunction<FieldTechnician> distance = t -> distanceToAssignedDock(t, boatPosition);
    Comparator<FieldTechnician> fewestOpenThenNearest =
        Comparator.comparingLong(this::openTicketsOf).thenComparingDouble(distance);

    Optional<FieldTechnician> responsible =
        technicians.stream()
            .filter(t -> t.isAssignedTo(dockId))
            .findFirst()
            .or(
                () ->
                    technicians.stream()
                        .filter(t -> Double.isFinite(distance.applyAsDouble(t)))
                        .min(Comparator.comparingDouble(distance)));

    return responsible
        .filter(t -> openTicketsOf(t) < maxOpenTickets)
        .or(() -> technicians.stream().min(fewestOpenThenNearest));
  }

  private long openTicketsOf(FieldTechnician technician) {
    return openTickets.getOrDefault(technician.id(), 0L);
  }

  /**
   * The distance from the boat to the technician's assigned dock, not to where the technician is,
   * or infinity when it cannot be told.
   */
  private double distanceToAssignedDock(FieldTechnician technician, Position boatPosition) {
    Position dock = dockPositions.get(technician.assignedDockId());
    if (boatPosition == null || dock == null) {
      return Double.POSITIVE_INFINITY;
    }
    return boatPosition.distanceInMetresTo(dock);
  }
}
