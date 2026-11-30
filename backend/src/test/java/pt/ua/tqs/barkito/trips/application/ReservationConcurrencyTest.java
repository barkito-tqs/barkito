package pt.ua.tqs.barkito.trips.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import pt.ua.tqs.barkito.accounts.application.CustomerService;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatTransitionRefusedException;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.repository.InMemoryBoatRepository;
import pt.ua.tqs.barkito.fleet.repository.InMemoryDockRepository;
import pt.ua.tqs.barkito.trips.adapter.InMemoryCustomerProfiles;
import pt.ua.tqs.barkito.trips.repository.InMemoryReservationRepository;

/** SLO4 and BR3 under load: the real services and in-memory repositories, many threads at once. */
class ReservationConcurrencyTest {

  private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
  private static final Instant TEN_O_CLOCK = Instant.parse("2026-11-29T10:00:00Z");

  private InMemoryBoatRepository boatRepository;
  private InMemoryReservationRepository reservationRepository;
  private ReservationService service;

  @BeforeEach
  void realServices() {
    boatRepository = new InMemoryBoatRepository();
    reservationRepository = new InMemoryReservationRepository();
    BoatService boats = new BoatService(boatRepository, new InMemoryDockRepository(), event -> {});
    service =
        new ReservationService(
            reservationRepository,
            boats,
            new InMemoryCustomerProfiles(),
            // every account can pay: BR2 is not what this test is about
            mock(CustomerService.class),
            Clock.fixed(TEN_O_CLOCK, LISBON),
            event -> {});
  }

  private UUID anAvailableBoat() {
    BoatStatus reading = new BoatStatus(80, UUID.randomUUID(), null, true, false, List.of());
    return boatRepository
        .save(
            Boat.restore(
                UUID.randomUUID(),
                "R-01",
                BoatType.STANDARD,
                UUID.randomUUID(),
                BoatState.AVAILABLE,
                reading))
        .id();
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
                  ActiveBoatExistsException.class,
                  BoatTransitionRefusedException.class);
        }
      }
      return successes;
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  void ofTenUsersReservingTheSameBoatExactlyOneSucceeds() throws Exception {
    UUID boat = anAvailableBoat();
    List<Callable<Object>> attempts = new ArrayList<>();
    for (int i = 0; i < 10; i++) {
      String customer = "user-" + i;
      attempts.add(() -> service.reserve(customer, boat));
    }

    assertThat(successesOf(attempts)).isEqualTo(1);
    assertThat(boatRepository.findById(boat).orElseThrow().state()).isEqualTo(BoatState.RESERVED);
  }

  @Test
  void oneUserReservingTwoBoatsAtOnceGetsOnlyOne() throws Exception {
    UUID first = anAvailableBoat();
    UUID second = anAvailableBoat();
    List<Callable<Object>> attempts =
        List.of(() -> service.reserve("user-1", first), () -> service.reserve("user-1", second));

    assertThat(successesOf(attempts)).isEqualTo(1);
    long reservedBoats =
        boatRepository.findAll().stream().filter(b -> b.state() == BoatState.RESERVED).count();
    assertThat(reservedBoats).isEqualTo(1);
  }
}
