package pt.ua.tqs.barkito.accounts.application;

import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.tqs.barkito.accounts.models.Customer;
import pt.ua.tqs.barkito.accounts.models.EndUserProfile;
import pt.ua.tqs.barkito.accounts.repository.CustomerRepository;

/**
 * End users' accounts. An account is registered, with the profile of the token, the first time its
 * subject is seen, and never updated from the token afterwards (D4). Each change reads the account
 * locked until its transaction ends, so that two requests of the same user cannot lose an update.
 */
@Service
@Transactional
public class CustomerService {

  private final CustomerRepository customers;
  private final Clock clock;

  public CustomerService(CustomerRepository customers, Clock clock) {
    this.customers = customers;
    this.clock = clock;
  }

  /**
   * The account of this end user, registered now with this profile if it does not exist yet. The
   * profile of an account that exists is left as it is.
   */
  public Customer findOrRegister(EndUserProfile profile) {
    return customers.findByIdpSubject(profile.idpSubject()).orElseGet(() -> register(profile));
  }

  /**
   * The account of this token subject. End-user requests register it first ({@link
   * #findOrRegister(EndUserProfile)}), so it exists for every caller of an end-user endpoint.
   *
   * @throws java.util.NoSuchElementException when the subject has no account
   */
  public Customer find(String idpSubject) {
    return customers.findByIdpSubject(idpSubject).orElseThrow();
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
    find(idpSubject).requireCanReserveOrUnlock(YearMonth.now(clock));
  }

  /**
   * BR3: locks the account until the transaction ends, so that a reservation and an unlock of the
   * same account queue and the second one sees the boat the first one gave it.
   */
  public void lockAccount(String idpSubject) {
    locked(idpSubject);
  }

  private Customer register(EndUserProfile profile) {
    Customer account =
        Customer.register(
            profile.idpSubject(),
            profile.name(),
            profile.email(),
            profile.birthDate(),
            Instant.now(clock));
    customers.registerIfAbsent(
        account.id(),
        account.idpSubject(),
        account.name(),
        account.email(),
        account.birthDate(),
        account.createdAt());
    return customers.findByIdpSubject(profile.idpSubject()).orElseThrow();
  }

  private Customer locked(String idpSubject) {
    return customers.findLockedByIdpSubject(idpSubject).orElseThrow();
  }
}
