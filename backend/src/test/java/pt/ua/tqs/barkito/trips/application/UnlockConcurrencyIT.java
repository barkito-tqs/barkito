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
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.context.ImportTestcontainers;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import pt.ua.tqs.barkito.PostgresTestcontainer;
import pt.ua.tqs.barkito.accounts.application.CustomerService;
import pt.ua.tqs.barkito.bdd.DevTokens;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.application.DockDetails;
import pt.ua.tqs.barkito.fleet.application.DockService;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatTransitionRefusedException;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.models.TestDocks;

/**
 * US-12 and BR3 under load: the real services and PostgreSQL, several threads at once. Only one of
 * several unlocks of a boat starts a trip, and an account gets at most one boat, whether it unlocks
 * two boats or reserves one while unlocking another. Everything stored is removed after each test,
 * as the database is shared with the other integration tests.
 */
@SpringBootTest
@ImportTestcontainers(PostgresTestcontainer.class)
@Requirement("BRK-52")
class UnlockConcurrencyIT {

  private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
  private static final Instant TEN_O_CLOCK = Instant.parse("2026-11-29T10:00:00Z");

  @Autowired private BoatService boats;

  @Autowired private DockService docks;

  @Autowired private UnlockService unlocks;

  @Autowired private ReservationService reservations;

  @Autowired private CustomerService customers;

  @Autowired private JdbcTemplate jdbc;

  private final List<UUID> createdDocks = new ArrayList<>();
  private final List<String> createdSubjects = new ArrayList<>();

  /** The services are the Spring beans, so their transactions are the real ones. */
  @TestConfiguration
  static class FixedClock {
    @Bean
    @Primary
    Clock tenOClock() {
      return Clock.fixed(TEN_O_CLOCK, LISBON);
    }
  }

  @AfterEach
  void removeWhatTheTestStored() {
    for (UUID dock : createdDocks) {
      String boatsOfTheDock = "select id from boat where home_dock_id = ?";
      jdbc.update(
          "delete from payment where trip_id in (select id from trip where boat_id in (%s))"
              .formatted(boatsOfTheDock),
          dock);
      jdbc.update("delete from trip where boat_id in (%s)".formatted(boatsOfTheDock), dock);
      jdbc.update(
          ("delete from payment where reservation_id in (select id from reservation where boat_id"
                  + " in (%s))")
              .formatted(boatsOfTheDock),
          dock);
      jdbc.update("delete from reservation where boat_id in (%s)".formatted(boatsOfTheDock), dock);
      jdbc.update("delete from boat where home_dock_id = ?", dock);
      jdbc.update("delete from berth where dock_id = ?", dock);
      jdbc.update("delete from dock where id = ?", dock);
    }
    for (String subject : createdSubjects) {
      jdbc.update(
          "delete from payment where customer_id in (select id from customer where idp_subject = ?)",
          subject);
      jdbc.update("delete from customer where idp_subject = ?", subject);
    }
  }

  /** A boat made the real way: registered, at a dock by a reading, then activated in a berth. */
  private Boat anAvailableBoat() {
    DockDetails dock = docks.register("Unlock " + UUID.randomUUID(), null, TestDocks.CANAL, 1);
    createdDocks.add(dock.dock().id());
    String code = "U-" + UUID.randomUUID().toString().substring(0, 8);
    UUID id = boats.register(code, BoatType.STANDARD, dock.dock().id()).id();
    boats.recordStatus(code, new BoatStatus(80, dock.dock().id(), null, true, true, List.of()));
    return boats.activate(id, dock.berths().get(0).id());
  }

  /** An end user with a valid card and no debt (BR2). */
  private String aCustomerWhoCanPay() {
    String subject = "unlock-user-" + UUID.randomUUID();
    createdSubjects.add(subject);
    customers.findOrRegister(DevTokens.profileOf(subject));
    customers.linkGatewayCustomer(subject, "cus_test");
    customers.savePaymentMethod(subject, "pm_test", YearMonth.of(2034, 12));
    return subject;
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
        } catch (ExecutionException refused) {
          assertThat(refused.getCause())
              .isInstanceOfAny(
                  BoatNotBookableException.class,
                  BoatTransitionRefusedException.class,
                  ActiveBoatExistsException.class,
                  NotTheReservedBoatException.class);
        }
      }
      return successes;
    } finally {
      pool.shutdownNow();
    }
  }

  private BoatState stateOf(Boat boat) {
    return boats.findById(boat.id()).orElseThrow().state();
  }

  @Test
  void ofFiveUsersUnlockingTheSameBoatExactlyOneStartsATrip() throws Exception {
    Boat boat = anAvailableBoat();
    List<Callable<Object>> attempts = new ArrayList<>();
    for (int i = 0; i < 5; i++) {
      String customer = aCustomerWhoCanPay();
      attempts.add(() -> unlocks.unlock(customer, boat.unlockCode(), 1));
    }

    assertThat(successesOf(attempts)).isEqualTo(1);
    assertThat(stateOf(boat)).isEqualTo(BoatState.IN_USE);
  }

  @Test
  void oneUserUnlockingTwoBoatsAtOnceGetsOnlyOne() throws Exception {
    Boat first = anAvailableBoat();
    Boat second = anAvailableBoat();
    String customer = aCustomerWhoCanPay();
    List<Callable<Object>> attempts =
        List.of(
            () -> unlocks.unlock(customer, first.unlockCode(), 1),
            () -> unlocks.unlock(customer, second.unlockCode(), 1));

    assertThat(successesOf(attempts)).isEqualTo(1);
    assertThat(Stream.of(first, second).map(this::stateOf))
        .containsExactlyInAnyOrder(BoatState.IN_USE, BoatState.AVAILABLE);
  }

  @Test
  void oneUserReservingAndUnlockingAtOnceGetsOnlyOneBoat() throws Exception {
    Boat reserved = anAvailableBoat();
    Boat unlocked = anAvailableBoat();
    String customer = aCustomerWhoCanPay();
    List<Callable<Object>> attempts =
        List.of(
            () -> reservations.reserve(customer, reserved.id()),
            () -> unlocks.unlock(customer, unlocked.unlockCode(), 1));

    assertThat(successesOf(attempts)).isEqualTo(1);
    long boatsOfTheUser =
        Stream.of(reserved, unlocked)
            .map(this::stateOf)
            .filter(s -> s != BoatState.AVAILABLE)
            .count();
    assertThat(boatsOfTheUser).isEqualTo(1);
  }
}
