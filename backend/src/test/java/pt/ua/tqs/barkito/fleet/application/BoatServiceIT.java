package pt.ua.tqs.barkito.fleet.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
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
import org.springframework.dao.DataAccessException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import pt.ua.tqs.barkito.PostgresTestcontainer;
import pt.ua.tqs.barkito.fleet.models.Berth;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatTransitionRefusedException;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.models.TestDocks;
import pt.ua.tqs.barkito.fleet.repository.BoatRepository;
import pt.ua.tqs.barkito.fleet.repository.DockRepository;

/** Boats under concurrent writers: the version makes the writers collide, never overwrite. */
@SpringBootTest
@ImportTestcontainers(PostgresTestcontainer.class)
@Requirement("BRK-45")
class BoatServiceIT {

  private static final int ROUNDS = 20;
  private static final int READING_BATTERY = 55;

  @Autowired private BoatService boats;

  @Autowired private DockService docks;

  @Autowired private DockRepository dockRepository;

  @MockitoSpyBean private BoatRepository boatRepository;

  /** An AVAILABLE boat with 80 % battery in a dock and berth of its own. */
  private Boat anAvailableBoat() {
    DockDetails dock = docks.register("Boats " + UUID.randomUUID(), null, TestDocks.CANAL, 1);
    String code = "I-" + UUID.randomUUID().toString().substring(0, 8);
    Boat boat = boats.register(code, BoatType.STANDARD, dock.dock().id());
    UUID berth = dock.berths().get(0).id();
    boats.recordStatus(code, new BoatStatus(80, dock.dock().id(), null, true, true, List.of()));
    return boats.activate(boat.id(), berth);
  }

  private static BoatStatus reading() {
    return new BoatStatus(READING_BATTERY, null, null, true, true, List.of());
  }

  /** An INACTIVE boat reporting that it is plugged in at the dock, ready to be activated. */
  private UUID aBoatWaitingAt(DockDetails dock) {
    String code = "I-" + UUID.randomUUID().toString().substring(0, 8);
    Boat boat = boats.register(code, BoatType.STANDARD, dock.dock().id());
    boats.recordStatus(code, new BoatStatus(80, dock.dock().id(), null, true, true, List.of()));
    return boat.id();
  }

  /** BR14: different berths, so only the lock on the dock makes the second boat see the first. */
  @Test
  @Requirement("BRK-69")
  void twoBoatsCannotTakeTheLastPlaceOfADock() throws Exception {
    ExecutorService pool = Executors.newFixedThreadPool(2);
    try {
      for (int round = 0; round < ROUNDS; round++) {
        DockDetails dock = docks.register("Last " + UUID.randomUUID(), null, TestDocks.CANAL, 2);
        dock.dock().setBerthLimit(1, 2);
        dockRepository.saveAndFlush(dock.dock());
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boat>> activations = new ArrayList<>();
        for (Berth berth : dock.berths()) {
          UUID boat = aBoatWaitingAt(dock);
          activations.add(
              pool.submit(
                  () -> {
                    start.await();
                    return boats.activate(boat, berth.id());
                  }));
        }
        start.countDown();

        int moored = 0;
        for (Future<Boat> activation : activations) {
          try {
            activation.get();
            moored++;
          } catch (ExecutionException refused) {
            assertThat(refused.getCause())
                .isInstanceOf(BoatTransitionRefusedException.class)
                .hasMessageContaining("is full");
          }
        }
        assertThat(moored).isEqualTo(1);
      }
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  void aReadingThatCollidesWithAReservationIsRetried() throws Exception {
    ExecutorService pool = Executors.newFixedThreadPool(2);
    try {
      for (int round = 0; round < ROUNDS; round++) {
        Boat boat = anAvailableBoat();
        CountDownLatch start = new CountDownLatch(1);
        Future<Boolean> recorded =
            pool.submit(
                () -> {
                  start.await();
                  return boats.recordStatus(boat.code(), reading()).isPresent();
                });
        Future<Boat> reserved =
            pool.submit(
                () -> {
                  start.await();
                  return boats.reserve(boat.id());
                });
        start.countDown();

        assertThat(recorded.get()).isTrue();
        try {
          reserved.get();
        } catch (ExecutionException lostTheRace) {
          assertThat(lostTheRace.getCause()).isInstanceOf(BoatTransitionRefusedException.class);
        }
        assertThat(boats.findById(boat.id()).orElseThrow().status().orElseThrow().batteryPercent())
            .isEqualTo(READING_BATTERY);
      }
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  void aReadingThatKeepsCollidingFailsWithADataAccessException() {
    Boat boat = anAvailableBoat();
    clearInvocations(boatRepository);
    doThrow(new ObjectOptimisticLockingFailureException(Boat.class, boat.id()))
        .when(boatRepository)
        .saveAndFlush(any(Boat.class));

    assertThatThrownBy(() -> boats.recordStatus(boat.code(), reading()))
        .isInstanceOf(DataAccessException.class);

    // the first attempt and every retry
    verify(boatRepository, times((int) BoatService.READING_RETRIES + 1))
        .saveAndFlush(any(Boat.class));
  }

  @Test
  void aReadingThatCollidesOnceIsStoredByTheRetry() {
    Boat boat = anAvailableBoat();
    clearInvocations(boatRepository);
    doThrow(new ObjectOptimisticLockingFailureException(Boat.class, boat.id()))
        // then the spy's own answer, which stores the boat as the real repository does
        .doAnswer(
            call ->
                mockingDetails(boatRepository)
                    .getMockCreationSettings()
                    .getDefaultAnswer()
                    .answer(call))
        .when(boatRepository)
        .saveAndFlush(any(Boat.class));

    assertThat(boats.recordStatus(boat.code(), reading())).isPresent();

    verify(boatRepository, times(2)).saveAndFlush(any(Boat.class));
    assertThat(boats.findById(boat.id()).orElseThrow().status())
        .hasValueSatisfying(
            status -> assertThat(status.batteryPercent()).isEqualTo(READING_BATTERY));
  }
}
