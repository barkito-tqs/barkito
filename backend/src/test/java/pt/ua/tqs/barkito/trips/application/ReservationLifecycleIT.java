package pt.ua.tqs.barkito.trips.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.context.ImportTestcontainers;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import pt.ua.tqs.barkito.PostgresTestcontainer;
import pt.ua.tqs.barkito.accounts.application.CustomerService;
import pt.ua.tqs.barkito.bdd.DevTokens;
import pt.ua.tqs.barkito.bdd.TestClock;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.application.DockDetails;
import pt.ua.tqs.barkito.fleet.application.DockService;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.models.TestDocks;
import pt.ua.tqs.barkito.trips.models.Reservation;
import pt.ua.tqs.barkito.trips.models.ReservationEndReason;
import pt.ua.tqs.barkito.trips.models.ReservationEnded;
import pt.ua.tqs.barkito.trips.models.ReservationStatus;

/**
 * US-11 against PostgreSQL: cancelling, expiring and fault-cancelling a reservation, with the hold
 * fee and the boat (BR8–BR10), and the races between them. The expiry job is off: each test moves
 * the clock and expires reservations itself. Every test removes what it stored, because the
 * integration tests share one database: the REPAIR tickets of its faulty boats would otherwise fill
 * up the technicians other tests count on (BR17).
 */
@SpringBootTest(properties = ReservationExpiryJob.ENABLED + "=false")
@ImportTestcontainers(PostgresTestcontainer.class)
@RecordApplicationEvents
@Requirement("BRK-51")
class ReservationLifecycleIT {

  private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
  private static final Duration HELD_FOR_4_20 = Duration.ofMinutes(4).plusSeconds(20);

  @Autowired private BoatService boats;

  @Autowired private DockService docks;

  @Autowired private ReservationService service;

  @Autowired private CustomerService customers;

  @Autowired private TestClock clock;

  @Autowired private ApplicationEvents events;

  @Autowired private JdbcTemplate jdbc;

  private final List<UUID> createdBoats = new ArrayList<>();
  private final List<UUID> createdDocks = new ArrayList<>();
  private final List<String> createdCustomers = new ArrayList<>();

  /** The clock each test moves; reservations are accepted from 08:00 to 21:45 (BR6). */
  @TestConfiguration
  static class MovableClock {
    @Bean
    @Primary
    TestClock movableClock() {
      return new TestClock(LISBON);
    }
  }

  /** A boat made the real way, with the code telemetry finds it by. */
  private record TestBoat(UUID id, String code, UUID dock) {}

  @BeforeEach
  void tenOClock() {
    clock.set(LocalDate.of(2026, 12, 1).atTime(10, 0).atZone(LISBON).toInstant());
  }

  @AfterEach
  void removeWhatTheTestStored() {
    for (UUID boat : createdBoats) {
      jdbc.update(
          "delete from ticket_note where ticket_id in (select id from ticket where boat_id = ?)",
          boat);
      jdbc.update("delete from ticket where boat_id = ?", boat);
      jdbc.update(
          "delete from payment where reservation_id in (select id from reservation where boat_id = ?)",
          boat);
      jdbc.update("delete from reservation where boat_id = ?", boat);
      jdbc.update("delete from boat where id = ?", boat);
    }
    for (UUID dock : createdDocks) {
      jdbc.update("delete from berth where dock_id = ?", dock);
      jdbc.update("delete from dock where id = ?", dock);
    }
    for (String customer : createdCustomers) {
      jdbc.update("delete from customer where idp_subject = ?", customer);
    }
    createdBoats.clear();
    createdDocks.clear();
    createdCustomers.clear();
  }

  private TestBoat anAvailableBoat(BoatType type) {
    DockDetails dock = docks.register("Lifecycle " + UUID.randomUUID(), null, TestDocks.CANAL, 1);
    String code = "L-" + UUID.randomUUID().toString().substring(0, 8);
    createdDocks.add(dock.dock().id());
    UUID id = boats.register(code, type, dock.dock().id()).id();
    createdBoats.add(id);
    UUID berth = dock.berths().get(0).id();
    boats.recordStatus(code, reading(dock.dock().id(), List.of()));
    boats.activate(id, berth);
    return new TestBoat(id, code, dock.dock().id());
  }

  private static BoatStatus reading(UUID dock, List<String> faults) {
    return new BoatStatus(80, dock, null, true, true, faults);
  }

  private String aCustomerWhoCanPay() {
    String subject = "user-" + UUID.randomUUID();
    createdCustomers.add(subject);
    customers.findOrRegister(DevTokens.profileOf(subject));
    customers.linkGatewayCustomer(subject, "cus_test");
    customers.savePaymentMethod(subject, "pm_test", YearMonth.of(2034, 12));
    return subject;
  }

  private void advance(Duration duration) {
    clock.set(clock.instant().plus(duration));
  }

  private BoatState stateOf(TestBoat boat) {
    return boats.findById(boat.id()).map(Boat::state).orElseThrow();
  }

  private List<ReservationEnded> ended(UUID reservationId) {
    return events.stream(ReservationEnded.class)
        .filter(event -> event.reservationId().equals(reservationId))
        .toList();
  }

  @Test
  void cancellingChargesTheStartedMinutesFreesTheBoatAndAnnouncesTheFee() {
    TestBoat boat = anAvailableBoat(BoatType.STANDARD);
    String customer = aCustomerWhoCanPay();
    Reservation reservation = service.reserve(customer, boat.id());
    advance(HELD_FOR_4_20);

    Reservation cancelled = service.cancel(customer, reservation.id());

    assertThat(cancelled.status()).isEqualTo(ReservationStatus.CANCELLED);
    assertThat(cancelled.endReason()).isEqualTo(ReservationEndReason.CANCELLED_BY_USER);
    assertThat(cancelled.holdFeeCents()).isEqualTo(125);
    assertThat(stateOf(boat)).isEqualTo(BoatState.AVAILABLE);
    assertThat(ended(reservation.id()))
        .singleElement()
        .satisfies(event -> assertThat(event.holdFeeCents()).isEqualTo(125));
  }

  @Test
  void cancellingAnXlChargesItsPrice() {
    TestBoat boat = anAvailableBoat(BoatType.XL);
    String customer = aCustomerWhoCanPay();
    Reservation reservation = service.reserve(customer, boat.id());
    advance(HELD_FOR_4_20);

    assertThat(service.cancel(customer, reservation.id()).holdFeeCents()).isEqualTo(250);
  }

  @Test
  void cancellingAfterTheHoldExpiresInsteadAndPaysTheMaximum() {
    TestBoat boat = anAvailableBoat(BoatType.STANDARD);
    String customer = aCustomerWhoCanPay();
    Reservation reservation = service.reserve(customer, boat.id());
    advance(Reservation.HOLD);

    Reservation ended = service.cancel(customer, reservation.id());

    assertThat(ended.status()).isEqualTo(ReservationStatus.EXPIRED);
    assertThat(ended.holdFeeCents()).isEqualTo(375);
    assertThat(stateOf(boat)).isEqualTo(BoatState.AVAILABLE);
  }

  @Test
  void cancellingAnotherCustomersReservationIsNotFoundAndLeavesItActive() {
    TestBoat boat = anAvailableBoat(BoatType.STANDARD);
    String ana = aCustomerWhoCanPay();
    Reservation reservation = service.reserve(ana, boat.id());
    String rui = aCustomerWhoCanPay();
    UUID id = reservation.id();

    assertThatThrownBy(() -> service.cancel(rui, id))
        .isInstanceOf(ReservationNotFoundException.class);
    assertThat(service.current(ana)).map(Reservation::id).contains(id);
  }

  @Test
  void cancellingAnUnknownReservationIsNotFound() {
    String customer = aCustomerWhoCanPay();
    UUID unknown = UUID.randomUUID();

    assertThatThrownBy(() -> service.cancel(customer, unknown))
        .isInstanceOf(ReservationNotFoundException.class);
  }

  @Test
  void cancellingTwiceIsRefusedAndTheFeeIsAnnouncedOnce() {
    TestBoat boat = anAvailableBoat(BoatType.STANDARD);
    String customer = aCustomerWhoCanPay();
    Reservation reservation = service.reserve(customer, boat.id());
    advance(Duration.ofMinutes(1));
    service.cancel(customer, reservation.id());
    UUID id = reservation.id();

    assertThatThrownBy(() -> service.cancel(customer, id))
        .isInstanceOf(ReservationNotActiveException.class);
    assertThat(ended(id)).hasSize(1);
  }

  @Test
  void cancellingAfterTheJobExpiredItIsRefused() {
    TestBoat boat = anAvailableBoat(BoatType.STANDARD);
    String customer = aCustomerWhoCanPay();
    Reservation reservation = service.reserve(customer, boat.id());
    advance(Reservation.HOLD);
    service.expire(reservation.id());
    UUID id = reservation.id();

    assertThatThrownBy(() -> service.cancel(customer, id))
        .isInstanceOf(ReservationNotActiveException.class);
  }

  @Test
  void onlyReservationsAtTheirExpiryAreDueAndExpireAtTheMaximum() {
    TestBoat xl = anAvailableBoat(BoatType.XL);
    String ana = aCustomerWhoCanPay();
    Reservation first = service.reserve(ana, xl.id());
    advance(Duration.ofMinutes(5));
    TestBoat standard = anAvailableBoat(BoatType.STANDARD);
    String rui = aCustomerWhoCanPay();
    Reservation second = service.reserve(rui, standard.id());
    advance(Duration.ofMinutes(10));

    assertThat(service.dueReservations()).contains(first.id()).doesNotContain(second.id());
    Optional<Reservation> expired = service.expire(first.id());

    assertThat(expired)
        .hasValueSatisfying(
            r -> {
              assertThat(r.status()).isEqualTo(ReservationStatus.EXPIRED);
              assertThat(r.holdFeeCents()).isEqualTo(750);
              assertThat(r.endedAt()).isEqualTo(first.expiresAt());
            });
    assertThat(stateOf(xl)).isEqualTo(BoatState.AVAILABLE);
    assertThat(service.expire(second.id())).isEmpty();
    assertThat(service.current(rui)).map(Reservation::id).contains(second.id());
  }

  @Test
  void stillHeldOneSecondBeforeTheExpiry() {
    TestBoat boat = anAvailableBoat(BoatType.STANDARD);
    String customer = aCustomerWhoCanPay();
    Reservation reservation = service.reserve(customer, boat.id());
    advance(Reservation.HOLD.minusSeconds(1));

    assertThat(service.current(customer)).map(Reservation::id).contains(reservation.id());
    assertThat(stateOf(boat)).isEqualTo(BoatState.RESERVED);
  }

  @Test
  void readingTheReservationAfterItsHoldExpiresItWithoutTheJob() {
    TestBoat boat = anAvailableBoat(BoatType.STANDARD);
    String customer = aCustomerWhoCanPay();
    service.reserve(customer, boat.id());
    advance(Reservation.HOLD);

    assertThat(service.current(customer)).isEmpty();
    assertThat(service.latest(customer))
        .hasValueSatisfying(r -> assertThat(r.status()).isEqualTo(ReservationStatus.EXPIRED));
    assertThat(stateOf(boat)).isEqualTo(BoatState.AVAILABLE);
  }

  @Test
  void oneExpiryDoesNotBlockAndTheSameBoatCanBeReservedAgainAtOnce() {
    TestBoat boat = anAvailableBoat(BoatType.STANDARD);
    String customer = aCustomerWhoCanPay();
    service.reserve(customer, boat.id());
    advance(Reservation.HOLD);

    Reservation again = service.reserve(customer, boat.id());

    assertThat(again.status()).isEqualTo(ReservationStatus.ACTIVE);
  }

  @Test
  void twoExpiriesBlockTheNextReservation() {
    TestBoat boat = anAvailableBoat(BoatType.STANDARD);
    String customer = aCustomerWhoCanPay();
    service.reserve(customer, boat.id());
    advance(Reservation.HOLD);
    service.reserve(customer, boat.id());
    advance(Reservation.HOLD);
    UUID boatId = boat.id();

    assertThatThrownBy(() -> service.reserve(customer, boatId))
        .isInstanceOfSatisfying(
            ReservationRefusedException.class, e -> assertThat(e.rule()).isEqualTo("BR9"));
  }

  @Test
  void aFaultOnTheReservedBoatCancelsWithNoFeeAndKeepsTheBoatForRepair() {
    TestBoat boat = anAvailableBoat(BoatType.XL);
    String customer = aCustomerWhoCanPay();
    Reservation reservation = service.reserve(customer, boat.id());
    advance(Duration.ofMinutes(7));

    boats.recordStatus(boat.code(), reading(boat.dock(), List.of("MOTOR")));

    assertThat(service.latest(customer))
        .hasValueSatisfying(
            r -> {
              assertThat(r.status()).isEqualTo(ReservationStatus.CANCELLED);
              assertThat(r.endReason()).isEqualTo(ReservationEndReason.BOAT_FAULT);
              assertThat(r.holdFeeCents()).isEqualTo(Reservation.NO_FEE);
            });
    assertThat(stateOf(boat)).isEqualTo(BoatState.REPAIR_REQUIRED);
    assertThat(ended(reservation.id()))
        .singleElement()
        .satisfies(event -> assertThat(event.holdFeeCents()).isZero());
  }

  /** Runs both at the same moment and returns what each threw, or null when it succeeded. */
  private static List<Throwable> together(Callable<?> first, Callable<?> second) throws Exception {
    ExecutorService pool = Executors.newFixedThreadPool(2);
    CountDownLatch start = new CountDownLatch(1);
    try {
      List<Future<?>> results = new ArrayList<>();
      for (Callable<?> attempt : List.of(first, second)) {
        results.add(
            pool.submit(
                () -> {
                  start.await();
                  return attempt.call();
                }));
      }
      start.countDown();
      List<Throwable> failures = new ArrayList<>();
      for (Future<?> result : results) {
        try {
          result.get();
          failures.add(null);
        } catch (ExecutionException e) {
          failures.add(e.getCause());
        }
      }
      return failures;
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  void aReservationAndAFaultAtTheSameTimeNeverLeaveAnActiveReservationOnABrokenBoat()
      throws Exception {
    for (int round = 0; round < 10; round++) {
      TestBoat boat = anAvailableBoat(BoatType.STANDARD);
      String customer = aCustomerWhoCanPay();

      together(
          () -> service.reserve(customer, boat.id()),
          () -> boats.recordStatus(boat.code(), reading(boat.dock(), List.of("MOTOR"))));

      assertThat(stateOf(boat)).isEqualTo(BoatState.REPAIR_REQUIRED);
      assertThat(service.current(customer)).isEmpty();
      service
          .latest(customer)
          .ifPresent(r -> assertThat(r.endReason()).isEqualTo(ReservationEndReason.BOAT_FAULT));
    }
  }

  @Test
  void aCancelAndTheExpiryAtTheSameTimeEndTheReservationOnce() throws Exception {
    for (int round = 0; round < 10; round++) {
      TestBoat boat = anAvailableBoat(BoatType.STANDARD);
      String customer = aCustomerWhoCanPay();
      Reservation reservation = service.reserve(customer, boat.id());
      advance(Reservation.HOLD);

      List<Throwable> failures =
          together(
              () -> service.cancel(customer, reservation.id()),
              () -> service.expire(reservation.id()));

      assertThat(failures)
          .allSatisfy(
              failure ->
                  assertThat(failure)
                      .satisfiesAnyOf(
                          f -> assertThat(f).isNull(),
                          f -> assertThat(f).isInstanceOf(ReservationNotActiveException.class),
                          f ->
                              assertThat(f)
                                  .isInstanceOf(
                                      org.springframework.dao.OptimisticLockingFailureException
                                          .class)));
      assertThat(service.latest(customer))
          .hasValueSatisfying(r -> assertThat(r.status()).isEqualTo(ReservationStatus.EXPIRED));
      assertThat(stateOf(boat)).isEqualTo(BoatState.AVAILABLE);
      tenOClock();
    }
  }
}
