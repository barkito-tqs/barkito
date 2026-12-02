package pt.ua.tqs.barkito.maintenance.models;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.Objects;
import java.util.UUID;

/**
 * Operator staff in charge of one dock, who also help at the nearby docks that have no technician
 * (BR17). A technician signs in with the identity provider, whose token subject is {@code
 * idpSubject} (US-22). A dock has at most one technician; the operator assigns them (US-39).
 */
@Entity
@Table(name = "field_technician")
public class FieldTechnician {

  @Id private UUID id;

  @Column(name = "idp_subject", nullable = false, unique = true)
  private String idpSubject;

  @Column(nullable = false)
  private String name;

  @Column(name = "dock_id", nullable = false, unique = true)
  private UUID assignedDockId;

  protected FieldTechnician() {}

  public FieldTechnician(UUID id, String idpSubject, String name, UUID assignedDockId) {
    this.id = Objects.requireNonNull(id);
    this.idpSubject = Objects.requireNonNull(idpSubject);
    this.name = Objects.requireNonNull(name);
    this.assignedDockId = Objects.requireNonNull(assignedDockId);
  }

  public UUID id() {
    return id;
  }

  public String idpSubject() {
    return idpSubject;
  }

  public String name() {
    return name;
  }

  public UUID assignedDockId() {
    return assignedDockId;
  }

  public boolean isAssignedTo(UUID dockId) {
    return assignedDockId.equals(dockId);
  }

  /** US-39: the same technician, now in charge of this dock; open tickets are not affected. */
  public FieldTechnician movedTo(UUID dockId) {
    return new FieldTechnician(id, idpSubject, name, dockId);
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof FieldTechnician technician && id.equals(technician.id);
  }

  @Override
  public int hashCode() {
    return id.hashCode();
  }
}
