package pt.ua.tqs.barkito.trips.adapter;

import org.springframework.stereotype.Component;
import pt.ua.tqs.barkito.accounts.application.CustomerService;
import pt.ua.tqs.barkito.trips.models.CustomerProfile;
import pt.ua.tqs.barkito.trips.port.CustomerProfiles;

/**
 * Serves the profile from the account stored for the end user, with the birth date of the token.
 */
@Component
public class AccountsCustomerProfiles implements CustomerProfiles {

  private final CustomerService customers;

  public AccountsCustomerProfiles(CustomerService customers) {
    this.customers = customers;
  }

  @Override
  public CustomerProfile profileOf(String customerId) {
    return new CustomerProfile(customers.find(customerId).birthDate());
  }
}
