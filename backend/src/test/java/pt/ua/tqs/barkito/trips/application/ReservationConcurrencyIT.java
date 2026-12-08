package pt.ua.tqs.barkito.trips.application;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.context.ImportTestcontainers;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import pt.ua.tqs.barkito.PostgresTestcontainer;
import pt.ua.tqs.barkito.accounts.application.CustomerService;
import pt.ua.tqs.barkito.bdd.DevTokens;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.application.DockDetails;
import pt.ua.tqs.barkito.fleet.application.DockService;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatTransitionRefusedException;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.models.TestDocks;

/**
 * SLO4 and BR3 under load: the real services and PostgreSQL, many threads at once. The database is
 * shared with the other tests, so every boat here has a code and a dock of its own.
 */
@SpringBootTest
@ImportTestcontainers(PostgresTestcontainer.class)
@Requirement("BRK-50")
class ReservationConcurrencyIT {

  private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
  private static final Instant TEN_O_CLOCK = Instant.parse("2026-11-29T10:00:00Z");

  @Autowired private BoatService boats;

  @Autowired private DockService docks;

  @Autowired private ReservationService service;

  @Autowired private CustomerService customers;

  /** The service is the Spring bean, so its transaction is the real one; only the clock is set. */
  @TestConfiguration
  static class FixedClock {
    @Bean
    @Primary
    Clock tenOClock() {
      return Clock.fixed(TEN_O_CLOCK, LISBON);
    }
  }

  /** A boat made the real way: registered, at a dock by a reading, then activated in a berth. */
  private UUID anAvailableBoat() {
    String name = "Concurrency " + UUID.randomUUID();
    DockDetails dock = docks.register(name, null, TestDocks.CANAL, 1);
    String code = "R-" + UUID.randomUUID().toString().substring(0, 8);
    UUID id = boats.register(code, BoatType.STANDARD, dock.dock().id()).id();
    UUID berth = dock.berths().get(0).id();
    boats.recordStatus(code, new BoatStatus(80, dock.dock().id(), null, true, true, List.of()));
    return boats.activate(id, berth).id();
  }

  /** Runs every attempt at the same moment and returns how many succeeded. */
  private static long successesOf(List<Callable<Object>> attempts) throws Exception {
    ExecutorService pool = Executors.newFixedThreadPool(attempts.size());
    CountDownLatch start = new CountDownLatch(1);
    try {
      List<Future<Object>> results = new ArrayList<>();
      for (Callable<Object> attempt : attempts) {
        results.add(
            pool.submit(
                () -> {
                  start.await();
                  return attempt.call();
                }));
      }
      start.countDown();
      long successes = 0;
      for (Future<Object> result : results) {
        try {
          result.get();
          successes++;
        } catch (java.util.concurrent.ExecutionException refused) {
          assertThat(refused.getCause())
              .isInstanceOfAny(
                  BoatNotBookableException.class,
                  BoatTransitionRefusedException.class,
                  ActiveBoatExistsException.class);
        }
      }
      return successes;
    } finally {
      pool.shutdownNow();
    }
  }

  /** An end user with a valid card and no debt, so that BR2 lets them reserve (US-16). */
  private String aCustomerWhoCanPay() {
    String subject = "user-" + UUID.randomUUID();
    customers.findOrRegister(DevTokens.profileOf(subject));
    customers.linkGatewayCustomer(subject, "cus_test");
    customers.savePaymentMethod(subject, "pm_test", YearMonth.of(2034, 12));
    return subject;
  }

  @Test
  void ofTenUsersReservingTheSameBoatExactlyOneSucceeds() throws Exception {
    UUID boat = anAvailableBoat();
    List<Callable<Object>> attempts = new ArrayList<>();
    for (int i = 0; i < 10; i++) {
      String customer = aCustomerWhoCanPay();
      attempts.add(() -> service.reserve(customer, boat));
    }

    assertThat(successesOf(attempts)).isEqualTo(1);
    assertThat(boats.findById(boat).orElseThrow().state()).isEqualTo(BoatState.RESERVED);
  }

  @Test
  void oneUserReservingTwoBoatsAtOnceGetsOnlyOne() throws Exception {
    UUID first = anAvailableBoat();
    UUID second = anAvailableBoat();
    String customer = aCustomerWhoCanPay();
    List<Callable<Object>> attempts =
        List.of(() -> service.reserve(customer, first), () -> service.reserve(customer, second));

    assertThat(successesOf(attempts)).isEqualTo(1);
    long reservedBoats =
        Stream.of(first, second)
            .filter(id -> boats.findById(id).orElseThrow().state() == BoatState.RESERVED)
            .count();
    long availableBoats =
        Stream.of(first, second)
            .filter(id -> boats.findById(id).orElseThrow().state() == BoatState.AVAILABLE)
            .count();
    assertThat(reservedBoats).isEqualTo(1);
    assertThat(availableBoats).isEqualTo(1);
  }
}
