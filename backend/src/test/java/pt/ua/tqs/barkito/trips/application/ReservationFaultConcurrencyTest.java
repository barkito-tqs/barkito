package pt.ua.tqs.barkito.trips.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.context.ApplicationEventPublisher;
import pt.ua.tqs.barkito.accounts.application.CustomerService;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStateChanged;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.repository.DockRepository;
import pt.ua.tqs.barkito.fleet.repository.InMemoryBoatRepository;
import pt.ua.tqs.barkito.trips.models.CustomerProfile;
import pt.ua.tqs.barkito.trips.models.Reservation;
import pt.ua.tqs.barkito.trips.models.ReservationEndReason;
import pt.ua.tqs.barkito.trips.port.CustomerProfiles;
import pt.ua.tqs.barkito.trips.repository.InMemoryReservationRepository;

/**
 * BR10 with real fleet and trips services: a reservation and a fault on the same boat at the same
 * time never deadlock, and never leave an active reservation on a boat waiting for repair.
 */
class ReservationFaultConcurrencyTest {

  private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
  private static final int ROUNDS = 50;

  private final InMemoryBoatRepository boatRepository = new InMemoryBoatRepository();
  private ReservationService reservations;
  private final BoatService boats =
      new BoatService(boatRepository, mock(DockRepository.class), toReservations());

  private ApplicationEventPublisher toReservations() {
    return event -> {
      if (event instanceof BoatStateChanged change) {
        reservations.onBoatStateChanged(change);
      }
    };
  }

  private ReservationService newReservationService() {
    CustomerProfiles profiles = mock(CustomerProfiles.class);
    when(profiles.profileOf(any())).thenReturn(CustomerProfile.eligibleAdult());
    Clock tenOClock =
        Clock.fixed(LocalDate.of(2026, 12, 1).atTime(10, 0).atZone(LISBON).toInstant(), LISBON);
    return new ReservationService(
        new InMemoryReservationRepository(),
        boats,
        profiles,
        mock(CustomerService.class),
        tenOClock,
        event -> {});
  }

  private static BoatStatus reading(List<String> faults) {
    return new BoatStatus(80, UUID.randomUUID(), null, true, false, faults);
  }

  @Test
  @Timeout(value = 20, unit = TimeUnit.SECONDS)
  void aReservationAndAFaultAtTheSameTimeNeverDeadlockNorLeaveAnActiveReservationOnABrokenBoat()
      throws Exception {
    reservations = newReservationService();
    ExecutorService pool = Executors.newFixedThreadPool(2);
    try {
      for (int round = 0; round < ROUNDS; round++) {
        String code = "C-" + round;
        String customer = "customer-" + round;
        Boat boat =
            boatRepository.save(
                Boat.restore(
                    UUID.randomUUID(),
                    code,
                    BoatType.STANDARD,
                    UUID.randomUUID(),
                    BoatState.AVAILABLE,
                    reading(List.of())));
        CountDownLatch start = new CountDownLatch(1);
        Future<?> reserve =
            pool.submit(
                () -> {
                  start.await();
                  try {
                    reservations.reserve(customer, boat.id());
                  } catch (RuntimeException refused) {
                    // the fault came first: the boat is no longer bookable
                  }
                  return null;
                });
        Future<?> fault =
            pool.submit(
                () -> {
                  start.await();
                  return boats.recordStatus(code, reading(List.of("MOTOR")));
                });
        start.countDown();
        reserve.get();
        fault.get();

        assertThat(boats.findById(boat.id())).map(Boat::state).contains(BoatState.REPAIR_REQUIRED);
        assertThat(reservations.current(customer)).isEmpty();
        Optional<Reservation> latest = reservations.latest(customer);
        latest.ifPresent(
            r -> {
              assertThat(r.endReason()).isEqualTo(ReservationEndReason.BOAT_FAULT);
              assertThat(r.holdFeeCents()).isZero();
            });
      }
    } finally {
      pool.shutdownNow();
    }
  }
}
