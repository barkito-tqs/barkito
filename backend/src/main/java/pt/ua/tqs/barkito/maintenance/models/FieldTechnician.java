package pt.ua.tqs.barkito.maintenance.models;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.util.Collections;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Operator staff who handle the tickets of the docks they cover (BR17). A technician signs in with
 * the identity provider, whose token subject is {@code idpSubject} (US-22). A technician may cover
 * no dock yet; the operator assigns the docks (US-39).
 */
@Entity
@Table(name = "field_technician")
public class FieldTechnician {

  @Id private UUID id;

  @Column(name = "idp_subject", nullable = false, unique = true)
  private String idpSubject;

  @Column(nullable = false)
  private String name;

  @ElementCollection(fetch = FetchType.EAGER)
  @CollectionTable(name = "technician_dock", joinColumns = @JoinColumn(name = "technician_id"))
  @Column(name = "dock_id")
  private Set<UUID> coveredDockIds = new HashSet<>();

  protected FieldTechnician() {}

  public FieldTechnician(UUID id, String idpSubject, String name, Set<UUID> coveredDockIds) {
    this.id = Objects.requireNonNull(id);
    this.idpSubject = Objects.requireNonNull(idpSubject);
    this.name = Objects.requireNonNull(name);
    this.coveredDockIds = new HashSet<>(coveredDockIds);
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

  public Set<UUID> coveredDockIds() {
    return Collections.unmodifiableSet(coveredDockIds);
  }

  public boolean covers(UUID dockId) {
    return coveredDockIds.contains(dockId);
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
