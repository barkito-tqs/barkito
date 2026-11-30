package pt.ua.tqs.barkito.maintenance.models;

import java.util.Objects;
import java.util.UUID;

/**
 * Operator staff in charge of one dock, who also help at the nearby docks that have no technician
 * (BR17). A technician signs in with the identity provider, whose token subject is {@code
 * idpSubject} (US-22). A dock has at most one technician; the operator assigns them (US-39).
 */
public record FieldTechnician(UUID id, String idpSubject, String name, UUID assignedDockId) {

  public FieldTechnician {
    Objects.requireNonNull(id);
    Objects.requireNonNull(idpSubject);
    Objects.requireNonNull(name);
    Objects.requireNonNull(assignedDockId);
  }

  public boolean isAssignedTo(UUID dockId) {
    return assignedDockId.equals(dockId);
  }

  /** US-39: the same technician, now in charge of this dock; open tickets are not affected. */
  public FieldTechnician movedTo(UUID dockId) {
    return new FieldTechnician(id, idpSubject, name, dockId);
  }
}
