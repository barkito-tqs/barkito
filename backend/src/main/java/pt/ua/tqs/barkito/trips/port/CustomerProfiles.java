package pt.ua.tqs.barkito.trips.port;

import pt.ua.tqs.barkito.trips.models.CustomerProfile;

/**
 * Where the profile of a customer comes from. Temporary: once the accounts and payments modules
 * exist (US-01, US-16, US-17), the adapter asks their services instead.
 */
public interface CustomerProfiles {

  /** The profile of the customer with this token subject. */
  CustomerProfile profileOf(String customerId);
}
