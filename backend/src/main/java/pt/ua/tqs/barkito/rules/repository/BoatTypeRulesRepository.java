package pt.ua.tqs.barkito.rules.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.rules.models.BoatTypeRules;

public interface BoatTypeRulesRepository extends JpaRepository<BoatTypeRules, BoatType> {}
