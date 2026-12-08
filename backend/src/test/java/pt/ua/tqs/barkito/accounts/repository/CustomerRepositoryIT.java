package pt.ua.tqs.barkito.accounts.repository;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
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
@Requirement("BRK-47")
class CustomerRepositoryIT {

  @Autowired private CustomerRepository customers;

  @Autowired private EntityManager entityManager;

  @Autowired private JdbcTemplate jdbc;

  private static final Instant CREATED_AT = Instant.parse("2026-11-05T10:15:30Z");

  private static String aSubject() {
    return "idp-" + UUID.randomUUID();
  }

  private void register(UUID id, String subject) {
    customers.registerIfAbsent(
        id, subject, "Ana Silva", "ana@example.com", LocalDate.of(2001, 3, 4), CREATED_AT);
  }

  @Test
  void savesAndReadsTheProfile() {
    String subject = aSubject();

    register(UUID.randomUUID(), subject);
    entityManager.clear();
    Customer account = customers.findByIdpSubject(subject).orElseThrow();

    assertThat(account.name()).isEqualTo("Ana Silva");
    assertThat(account.email()).isEqualTo("ana@example.com");
    assertThat(account.birthDate()).isEqualTo(LocalDate.of(2001, 3, 4));
    assertThat(account.createdAt()).isEqualTo(Instant.parse("2026-11-05T10:15:30Z"));
  }

  @Test
  void aSecondRegistrationOfTheSameSubjectDoesNotChangeTheProfile() {
    String subject = aSubject();
    register(UUID.randomUUID(), subject);

    customers.registerIfAbsent(
        UUID.randomUUID(),
        subject,
        "Other Name",
        "other@example.com",
        LocalDate.of(1999, 9, 9),
        Instant.parse("2027-01-01T00:00:00Z"));
    entityManager.clear();
    Customer account = customers.findByIdpSubject(subject).orElseThrow();

    assertThat(account.name()).isEqualTo("Ana Silva");
    assertThat(account.email()).isEqualTo("ana@example.com");
    assertThat(account.birthDate()).isEqualTo(LocalDate.of(2001, 3, 4));
    assertThat(account.createdAt()).isEqualTo(Instant.parse("2026-11-05T10:15:30Z"));
  }

  @Test
  void registersAnAccountOnlyOnceForOneSubject() {
    String subject = aSubject();
    UUID first = UUID.randomUUID();

    register(first, subject);
    register(UUID.randomUUID(), subject);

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
  @Requirement("BRK-54")
  void storesThePaymentMethodAndTheMonthItExpires() {
    String subject = aSubject();
    register(UUID.randomUUID(), subject);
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
