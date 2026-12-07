package pt.ua.tqs.barkito.accounts.application;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pt.ua.tqs.barkito.accounts.models.Customer;
import pt.ua.tqs.barkito.accounts.repository.CustomerRepository;

/** BR3: reserving and unlocking queue on the account, so only one of them gives it a boat. */
@ExtendWith(MockitoExtension.class)
class CustomerServiceTest {

  private static final String SUBJECT = "dev-end_user";

  @Mock private CustomerRepository customers;

  @Test
  void lockingTheAccountLocksItsRow() {
    Customer customer = Customer.register(SUBJECT);
    when(customers.findByIdpSubject(SUBJECT)).thenReturn(Optional.of(customer));
    when(customers.findLockedByIdpSubject(SUBJECT)).thenReturn(Optional.of(customer));

    new CustomerService(customers, Clock.systemUTC()).lockAccount(SUBJECT);

    verify(customers).findLockedByIdpSubject(SUBJECT);
  }
}
