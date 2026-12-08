package pt.ua.tqs.barkito.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import pt.ua.tqs.barkito.maintenance.models.MaintenanceRules;

/**
 * The single source of the maintenance rule parameters (BR17, BR18). The agreed SLAs (US-28) will
 * replace the defaults here, and nowhere else. The operating hours come from the rules of use
 * (US-26).
 */
@Configuration
public class MaintenanceRulesConfig {

  @Bean
  MaintenanceRules maintenanceRules() {
    return MaintenanceRules.DEFAULT;
  }
}
