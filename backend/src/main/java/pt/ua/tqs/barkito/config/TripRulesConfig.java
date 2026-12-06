package pt.ua.tqs.barkito.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import pt.ua.tqs.barkito.trips.models.TripRules;

/**
 * The single source of the trip rule parameters (BR12). The rules of use (US-26) will replace the
 * default here, and nowhere else.
 */
@Configuration
public class TripRulesConfig {

  @Bean
  TripRules tripRules() {
    return TripRules.DEFAULT;
  }
}
