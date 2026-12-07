package pt.ua.tqs.barkito.trips.port;

import pt.ua.tqs.barkito.trips.models.CustomerProfile;

/** Where the birth date of a customer comes from (BR1). */
public interface CustomerProfiles {

  /** The profile of the customer with this token subject. */
  CustomerProfile profileOf(String customerId);
}
