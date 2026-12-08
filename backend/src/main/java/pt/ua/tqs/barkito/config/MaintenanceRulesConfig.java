package pt.ua.tqs.barkito.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import pt.ua.tqs.barkito.maintenance.models.MaintenanceRules;

/**
 * The single source of the maintenance rule parameters set by the operator (BR17). The SLA
 * deadlines are set by the client manager (US-28, {@code SlaService}) and the operating hours come
 * from the rules of use (US-26).
 */
@Configuration
public class MaintenanceRulesConfig {

  @Bean
  MaintenanceRules maintenanceRules() {
    return MaintenanceRules.DEFAULT;
  }
}
