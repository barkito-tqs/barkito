package pt.ua.tqs.barkito.accounts.repository;

import java.util.Optional;
import pt.ua.tqs.barkito.accounts.models.Customer;

/** Reads and stores end users' accounts (US-16). */
public interface CustomerRepository {

  Customer save(Customer customer);

  Optional<Customer> findByIdpSubject(String idpSubject);
}
