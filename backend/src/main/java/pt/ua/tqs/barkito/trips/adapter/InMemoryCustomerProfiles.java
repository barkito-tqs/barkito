package pt.ua.tqs.barkito.trips.adapter;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;
import pt.ua.tqs.barkito.trips.models.CustomerProfile;
import pt.ua.tqs.barkito.trips.port.CustomerProfiles;

/**
 * Temporary profiles kept in memory: every customer is an eligible adult unless a test registers
 * another profile for them.
 */
@Component
public class InMemoryCustomerProfiles implements CustomerProfiles {

  private final Map<String, CustomerProfile> profiles = new ConcurrentHashMap<>();

  public void register(String customerId, CustomerProfile profile) {
    profiles.put(customerId, profile);
  }

  @Override
  public CustomerProfile profileOf(String customerId) {
    return profiles.getOrDefault(customerId, CustomerProfile.eligibleAdult());
  }
}
