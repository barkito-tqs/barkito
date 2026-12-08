package pt.ua.tqs.barkito.rules.repository;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import pt.ua.tqs.barkito.rules.models.UsageRules;

public interface UsageRulesRepository extends JpaRepository<UsageRules, UUID> {}
