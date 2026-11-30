package pt.ua.tqs.barkito.maintenance.repository;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Repository;
import pt.ua.tqs.barkito.maintenance.models.FieldTechnician;

@Repository
public class InMemoryFieldTechnicianRepository implements FieldTechnicianRepository {

  private final Map<UUID, FieldTechnician> technicians = new ConcurrentHashMap<>();

  @Override
  public FieldTechnician save(FieldTechnician technician) {
    technicians.put(technician.id(), technician);
    return technician;
  }

  @Override
  public Optional<FieldTechnician> findById(UUID id) {
    return Optional.ofNullable(technicians.get(id));
  }

  @Override
  public List<FieldTechnician> findAll() {
    return technicians.values().stream()
        .sorted(Comparator.comparing(FieldTechnician::name))
        .toList();
  }

  @Override
  public Optional<FieldTechnician> findByIdpSubject(String idpSubject) {
    return technicians.values().stream()
        .filter(technician -> technician.idpSubject().equals(idpSubject))
        .findFirst();
  }
}
