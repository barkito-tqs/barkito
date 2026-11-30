package pt.ua.tqs.barkito.accounts.application;

import java.time.Clock;
import java.time.YearMonth;
import org.springframework.stereotype.Service;
import pt.ua.tqs.barkito.accounts.models.Customer;
import pt.ua.tqs.barkito.accounts.repository.CustomerRepository;

/**
 * End users' accounts. An account is registered the first time its token subject is seen. The
 * changes are {@code synchronized} so that two requests of the same user cannot lose an update.
 */
@Service
public class CustomerService {

  private final CustomerRepository customers;
  private final Clock clock;

  public CustomerService(CustomerRepository customers, Clock clock) {
    this.customers = customers;
    this.clock = clock;
  }

  /** The account of this token subject, registered now if it does not exist yet. */
  public synchronized Customer findOrRegister(String idpSubject) {
    return customers
        .findByIdpSubject(idpSubject)
        .orElseGet(() -> customers.save(Customer.register(idpSubject)));
  }

  public synchronized Customer linkGatewayCustomer(String idpSubject, String gatewayCustomerId) {
    return customers.save(findOrRegister(idpSubject).linkGatewayCustomer(gatewayCustomerId));
  }

  /** US-16: saves a payment method and its expiry, replacing the previous one. */
  public synchronized Customer savePaymentMethod(
      String idpSubject, String paymentMethodId, YearMonth expiry) {
    return customers.save(findOrRegister(idpSubject).savePaymentMethod(paymentMethodId, expiry));
  }

  /** US-16: removes the saved payment method. */
  public synchronized Customer removePaymentMethod(String idpSubject) {
    return customers.save(findOrRegister(idpSubject).removePaymentMethod());
  }

  /**
   * BR2: refuses when the account cannot reserve or unlock a boat. Reserving (US-10) and unlocking
   * (US-12) call it before they change the boat.
   *
   * @throws pt.ua.tqs.barkito.accounts.models.ReserveOrUnlockRefusedException when refused
   */
  public void requireCanReserveOrUnlock(String idpSubject) {
    findOrRegister(idpSubject).requireCanReserveOrUnlock(YearMonth.now(clock));
  }
}
