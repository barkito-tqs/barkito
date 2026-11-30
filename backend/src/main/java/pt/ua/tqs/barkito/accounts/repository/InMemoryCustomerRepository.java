package pt.ua.tqs.barkito.accounts.repository;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Repository;
import pt.ua.tqs.barkito.accounts.models.Customer;

@Repository
public class InMemoryCustomerRepository implements CustomerRepository {

  private final Map<String, Customer> customers = new ConcurrentHashMap<>();

  @Override
  public Customer save(Customer customer) {
    customers.put(customer.idpSubject(), customer);
    return customer;
  }

  @Override
  public Optional<Customer> findByIdpSubject(String idpSubject) {
    return Optional.ofNullable(customers.get(idpSubject));
  }
}
