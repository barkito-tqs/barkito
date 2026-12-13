package pt.ua.tqs.barkito.trips.application;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Instant;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.context.ImportTestcontainers;
import pt.ua.tqs.barkito.PostgresTestcontainer;
import pt.ua.tqs.barkito.accounts.application.CustomerService;
import pt.ua.tqs.barkito.bdd.DevTokens;
import pt.ua.tqs.barkito.fleet.application.BerthLimitService;
import pt.ua.tqs.barkito.fleet.application.DockDetails;
import pt.ua.tqs.barkito.fleet.application.DockService;
import pt.ua.tqs.barkito.fleet.models.Berth;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.models.TestDocks;
import pt.ua.tqs.barkito.fleet.repository.BoatRepository;
import pt.ua.tqs.barkito.payments.application.DepositService;
import pt.ua.tqs.barkito.payments.models.PaymentKind;
import pt.ua.tqs.barkito.payments.repository.PaymentRepository;
import pt.ua.tqs.barkito.rules.models.RulesOfUse;
import pt.ua.tqs.barkito.trips.models.Trip;
import pt.ua.tqs.barkito.trips.models.TripStatus;
import pt.ua.tqs.barkito.trips.repository.TripRepository;

/**
 * BR14 under load: two boats cannot end a trip in the same berth, even when their telemetry places
 * both in it at once. The real services and PostgreSQL; the database is shared with the other
 * tests, so the dock and the boats here are this test's own.
 */
@SpringBootTest(properties = OvertimeWarningJob.ENABLED + "=false")
@ImportTestcontainers(PostgresTestcontainer.class)
@Requirement("BRK-53")
class TripEndConcurrencyIT {

  private static final int USERS = 5;
  private static final Instant UNLOCKED = Instant.parse("2026-11-30T10:00:00Z");

  @Autowired private TripService service;

  @Autowired private DockService docks;

  @Autowired private BerthLimitService berthLimits;

  @Autowired private BoatRepository boats;

  @Autowired private TripRepository trips;

  @Autowired private CustomerService customers;

  @Autowired private DepositService deposits;

  @Autowired private PaymentRepository payments;

  /** An end user on a trip in a boat that reports being at the dock. */
  private String aUserOnATripAt(UUID dock) {
    String subject = "user-" + UUID.randomUUID();
    customers.findOrRegister(DevTokens.profileOf(subject));
    customers.linkGatewayCustomer(subject, "cus_test");
    customers.savePaymentMethod(subject, "pm_test", YearMonth.of(2034, 12));
    String code = "E-" + UUID.randomUUID().toString().substring(0, 8);
    BoatStatus atTheDock = new BoatStatus(80, dock, null, false, false, List.of());
    Boat boat =
        boats.save(
            Boat.restore(
                UUID.randomUUID(), code, BoatType.STANDARD, dock, BoatState.IN_USE, atTheDock));
    Trip trip =
        trips.save(
            Trip.start(
                subject,
                boat.id(),
                BoatType.STANDARD,
                UNLOCKED,
                RulesOfUse.DEFAULT.maxTripMinutes(),
                1));
    deposits.hold(subject, trip.id(), BoatType.STANDARD);
    return subject;
  }

  /** Ends the trips of the users in one berth at the same moment. */
  private List<Throwable> endAtOnce(List<String> users, UUID berth) throws Exception {
    return endAtOnce(users, Collections.nCopies(users.size(), berth));
  }

  /**
   * Ends the trip of each user in the berth at the same place of the list, all at the same moment;
   * null for each end that succeeded.
   */
  private List<Throwable> endAtOnce(List<String> users, List<UUID> berths) throws Exception {
    ExecutorService pool = Executors.newFixedThreadPool(users.size());
    CountDownLatch start = new CountDownLatch(1);
    try {
      List<Future<TripDetails>> results = new ArrayList<>();
      for (int i = 0; i < users.size(); i++) {
        String user = users.get(i);
        UUID berth = berths.get(i);
        Callable<TripDetails> end =
            () -> {
              start.await();
              return service.endCurrentTrip(user, berth, null, null);
            };
        results.add(pool.submit(end));
      }
      start.countDown();
      List<Throwable> outcomes = new ArrayList<>();
      for (Future<TripDetails> result : results) {
        try {
          result.get();
          outcomes.add(null);
        } catch (ExecutionException failed) {
          outcomes.add(failed.getCause());
        }
      }
      return outcomes;
    } finally {
      pool.shutdownNow();
    }
  }

  private DockDetails aDockWith(int berths) {
    return docks.register("Concurrency " + UUID.randomUUID(), null, TestDocks.CANAL, berths);
  }

  /** The dock has a place for every boat, so only the berth they all chose stops them. */
  @Test
  void ofFiveBoatsEndingTheirTripsInOneBerthExactlyOneEndsThere() throws Exception {
    DockDetails dock = aDockWith(USERS);
    UUID berth = dock.berths().get(0).id();
    List<String> users = new ArrayList<>();
    for (int i = 0; i < USERS; i++) {
      users.add(aUserOnATripAt(dock.dock().id()));
    }

    List<Throwable> outcomes = endAtOnce(users, berth);

    assertThat(outcomes).filteredOn(Objects::isNull).hasSize(1);
    assertThat(outcomes)
        .filteredOn(Objects::nonNull)
        .allSatisfy(
            refused ->
                assertThat(refused)
                    .isInstanceOfSatisfying(
                        TripEndRefusedException.class,
                        e -> assertThat(e.reason()).isEqualTo(TripEndRefusal.BERTH_TAKEN)));
  }

  /** Each chose a free berth of their own, but the berth limit leaves one place for all of them. */
  @Test
  @Requirement("BRK-69")
  void ofFiveBoatsEndingInTheirOwnBerthsOnlyOneTakesTheLastPlaceOfTheDock() throws Exception {
    DockDetails dock = aDockWith(USERS);
    berthLimits.change(dock.dock().id(), 1);
    List<String> users = new ArrayList<>();
    for (int i = 0; i < USERS; i++) {
      users.add(aUserOnATripAt(dock.dock().id()));
    }

    List<Throwable> outcomes = endAtOnce(users, dock.berths().stream().map(Berth::id).toList());

    assertThat(outcomes).filteredOn(Objects::isNull).hasSize(1);
    assertThat(outcomes)
        .filteredOn(Objects::nonNull)
        .allSatisfy(
            refused ->
                assertThat(refused)
                    .isInstanceOfSatisfying(
                        TripEndRefusedException.class,
                        e -> assertThat(e.reason()).isEqualTo(TripEndRefusal.DOCK_FULL)));
  }

  /** A double click or a retry: the trip ends once, and the other request finds no trip. */
  @Test
  void aTripEndedTwiceAtOnceEndsOnceAndIsSettledOnce() throws Exception {
    DockDetails dock = aDockWith(1);
    String user = aUserOnATripAt(dock.dock().id());
    UUID trip = trips.findByCustomerIdAndStatus(user, TripStatus.IN_PROGRESS).orElseThrow().id();

    List<Throwable> outcomes = endAtOnce(List.of(user, user), dock.berths().get(0).id());

    assertThat(outcomes).filteredOn(Objects::isNull).hasSize(1);
    assertThat(outcomes)
        .filteredOn(Objects::nonNull)
        .singleElement()
        .isInstanceOf(NoTripInProgressException.class);
    assertThat(payments.findByTripIdAndKind(trip, PaymentKind.CAPTURE)).isPresent();
  }
}
