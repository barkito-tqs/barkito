package pt.ua.tqs.barkito.maintenance.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import pt.ua.tqs.barkito.maintenance.models.SlaDeadline;
import pt.ua.tqs.barkito.maintenance.models.TicketType;

public interface SlaDeadlineRepository extends JpaRepository<SlaDeadline, TicketType> {}
