package pt.ua.tqs.barkito.accounts.repository;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.EntityManager;
import java.time.YearMonth;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.testcontainers.context.ImportTestcontainers;
import org.springframework.jdbc.core.JdbcTemplate;
import pt.ua.tqs.barkito.PostgresTestcontainer;
import pt.ua.tqs.barkito.accounts.models.Customer;

@DataJpaTest
@ImportTestcontainers(PostgresTestcontainer.class)
class CustomerRepositoryIT {

  @Autowired private CustomerRepository customers;

  @Autowired private EntityManager entityManager;

  @Autowired private JdbcTemplate jdbc;

  private static String aSubject() {
    return "idp-" + UUID.randomUUID();
  }

  @Test
  void registersAnAccountOnlyOnceForOneSubject() {
    String subject = aSubject();
    UUID first = UUID.randomUUID();

    customers.registerIfAbsent(first, subject);
    customers.registerIfAbsent(UUID.randomUUID(), subject);

    assertThat(
            jdbc.queryForObject(
                "select count(*) from customer where idp_subject = ?", Integer.class, subject))
        .isEqualTo(1);
    Customer account = customers.findByIdpSubject(subject).orElseThrow();
    assertThat(account.id()).isEqualTo(first);
    assertThat(account.paymentMethodId()).isNull();
    assertThat(account.debtCents()).isZero();
  }

  @Test
  void storesThePaymentMethodAndTheMonthItExpires() {
    String subject = aSubject();
    customers.registerIfAbsent(UUID.randomUUID(), subject);
    Customer account = customers.findLockedByIdpSubject(subject).orElseThrow();
    account.linkGatewayCustomer("cus_1");
    account.savePaymentMethod("pm_1", YearMonth.of(2034, 12));
    customers.flush();

    entityManager.clear();
    Customer reloaded = customers.findByIdpSubject(subject).orElseThrow();

    assertThat(reloaded.gatewayCustomerId()).isEqualTo("cus_1");
    assertThat(reloaded.paymentMethodId()).isEqualTo("pm_1");
    assertThat(reloaded.paymentMethodExpiry()).isEqualTo(YearMonth.of(2034, 12));
  }

  @Test
  void findsNoAccountForAnUnknownSubject() {
    assertThat(customers.findByIdpSubject(aSubject())).isEmpty();
    assertThat(customers.findLockedByIdpSubject(aSubject())).isEmpty();
  }
}
