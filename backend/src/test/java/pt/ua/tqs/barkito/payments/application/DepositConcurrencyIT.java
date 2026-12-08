package pt.ua.tqs.barkito.payments.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Instant;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.context.ImportTestcontainers;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import pt.ua.tqs.barkito.PostgresTestcontainer;
import pt.ua.tqs.barkito.accounts.application.CustomerService;
import pt.ua.tqs.barkito.bdd.DevTokens;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.payments.models.Payment;
import pt.ua.tqs.barkito.payments.models.PaymentKind;
import pt.ua.tqs.barkito.payments.models.PaymentStatus;
import pt.ua.tqs.barkito.payments.repository.PaymentRepository;

/**
 * US-17 against PostgreSQL and the fake payment gateway: a trip's deposit is settled once even when
 * its end is reported several times at once, and the database keeps one deposit per trip. Every
 * test has an end user and a trip of its own, as the database is shared with the other tests.
 */
@SpringBootTest
@ImportTestcontainers(PostgresTestcontainer.class)
@Requirement("BRK-55")
class DepositConcurrencyIT {

  private static final int ATTEMPTS = 8;
  private static final int AMOUNT_DUE_CENTS = 1200;

  @Autowired private DepositService deposits;

  @Autowired private CustomerService customers;

  @Autowired private PaymentRepository payments;

  @Autowired private JdbcTemplate jdbc;

  private String anEndUserWithACard() {
    String subject = "deposit-it-" + UUID.randomUUID();
    customers.findOrRegister(DevTokens.profileOf(subject));
    customers.linkGatewayCustomer(subject, "cus_it_" + subject);
    customers.savePaymentMethod(subject, "pm_it", YearMonth.of(2034, 12));
    return subject;
  }

  private int rowsOf(UUID trip, PaymentKind kind) {
    return jdbc.queryForObject(
        "select count(*) from payment where trip_id = ? and kind = ?",
        Integer.class,
        trip,
        kind.name());
  }

  @Test
  void settlingOneTripManyTimesAtOnceSettlesItOnce() throws Exception {
    UUID trip = UUID.randomUUID();
    deposits.hold(anEndUserWithACard(), trip, BoatType.STANDARD);

    ExecutorService pool = Executors.newFixedThreadPool(ATTEMPTS);
    CountDownLatch start = new CountDownLatch(1);
    List<Future<?>> results = new ArrayList<>();
    try {
      for (int i = 0; i < ATTEMPTS; i++) {
        results.add(
            pool.submit(
                () -> {
                  start.await();
                  deposits.settle(trip, AMOUNT_DUE_CENTS);
                  return null;
                }));
      }
      start.countDown();
      int settled = 0;
      for (Future<?> result : results) {
        try {
          result.get();
          settled++;
        } catch (ExecutionException e) {
          assertThat(e.getCause()).isInstanceOf(IllegalStateException.class);
        }
      }
      assertThat(settled).isEqualTo(1);
    } finally {
      pool.shutdownNow();
    }
    assertThat(rowsOf(trip, PaymentKind.CAPTURE)).isEqualTo(1);
    assertThat(rowsOf(trip, PaymentKind.RELEASE)).isEqualTo(1);
    assertThat(rowsOf(trip, PaymentKind.CHARGE)).isZero();
  }

  @Test
  void theDatabaseKeepsOneDepositPerTrip() {
    UUID trip = UUID.randomUUID();
    deposits.hold(anEndUserWithACard(), trip, BoatType.STANDARD);
    UUID customerId =
        payments.findByTripIdAndKind(trip, PaymentKind.DEPOSIT).orElseThrow().customerId();
    Payment second =
        Payment.record(
            customerId,
            trip,
            PaymentKind.DEPOSIT,
            PaymentStatus.AUTHORISED,
            BoatType.STANDARD.depositCents(),
            "pi_second",
            Instant.now());

    assertThatThrownBy(() -> payments.saveAndFlush(second))
        .isInstanceOf(DataIntegrityViolationException.class);
  }
}
