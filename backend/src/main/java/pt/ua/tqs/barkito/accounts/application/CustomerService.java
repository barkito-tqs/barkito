package pt.ua.tqs.barkito.accounts.application;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.tqs.barkito.accounts.models.Customer;
import pt.ua.tqs.barkito.accounts.repository.CustomerRepository;

/**
 * End users' accounts. An account is registered the first time its token subject is seen. Each
 * change reads the account locked until its transaction ends, so that two requests of the same user
 * cannot lose an update.
 */
@Service
@Transactional
public class CustomerService {

  // Temporary: until the profile comes from the token, every account is registered with these
  // values, the same ones the V10 migration gives to the accounts that already existed.
  private static final String PLACEHOLDER_NAME = "Unknown";
  private static final String PLACEHOLDER_EMAIL_DOMAIN = "@invalid";
  private static final LocalDate PLACEHOLDER_BIRTH_DATE = LocalDate.of(1990, 1, 1);

  private final CustomerRepository customers;
  private final Clock clock;

  public CustomerService(CustomerRepository customers, Clock clock) {
    this.customers = customers;
    this.clock = clock;
  }

  /** The account of this token subject, registered now if it does not exist yet. */
  public Customer findOrRegister(String idpSubject) {
    return customers.findByIdpSubject(idpSubject).orElseGet(() -> register(idpSubject));
  }

  public Customer linkGatewayCustomer(String idpSubject, String gatewayCustomerId) {
    Customer customer = locked(idpSubject);
    customer.linkGatewayCustomer(gatewayCustomerId);
    return customer;
  }

  /** US-16: saves a payment method and its expiry, replacing the previous one. */
  public Customer savePaymentMethod(String idpSubject, String paymentMethodId, YearMonth expiry) {
    Customer customer = locked(idpSubject);
    customer.savePaymentMethod(paymentMethodId, expiry);
    return customer;
  }

  /** US-16: removes the saved payment method. */
  public Customer removePaymentMethod(String idpSubject) {
    Customer customer = locked(idpSubject);
    customer.removePaymentMethod();
    return customer;
  }

  /** The account with this id. */
  public Customer find(UUID customerId) {
    return customers.findById(customerId).orElseThrow();
  }

  /** BR2: adds an amount that could not be charged to the account's pending debt. */
  public Customer addDebt(UUID customerId, int cents) {
    Customer customer = customers.findLockedById(customerId).orElseThrow();
    customer.addDebt(cents);
    return customer;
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

  private Customer register(String idpSubject) {
    Customer account =
        Customer.register(
            idpSubject,
            PLACEHOLDER_NAME,
            idpSubject + PLACEHOLDER_EMAIL_DOMAIN,
            PLACEHOLDER_BIRTH_DATE,
            Instant.now(clock));
    customers.registerIfAbsent(
        account.id(),
        idpSubject,
        account.name(),
        account.email(),
        account.birthDate(),
        account.createdAt());
    return customers.findByIdpSubject(idpSubject).orElseThrow();
  }

  private Customer locked(String idpSubject) {
    findOrRegister(idpSubject);
    return customers.findLockedByIdpSubject(idpSubject).orElseThrow();
  }
}
