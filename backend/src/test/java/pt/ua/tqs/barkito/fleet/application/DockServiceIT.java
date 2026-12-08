package pt.ua.tqs.barkito.fleet.application;

import static org.assertj.core.api.Assertions.assertThat;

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
import pt.ua.tqs.barkito.PostgresTestcontainer;
import pt.ua.tqs.barkito.fleet.models.TestDocks;

/** The database, not a lock in the service, keeps two docks from taking one name. */
@SpringBootTest
@ImportTestcontainers(PostgresTestcontainer.class)
@Requirement("BRK-43")
class DockServiceIT {

  private static final int REQUESTS = 10;

  @Autowired private DockService docks;

  @Test
  void concurrentRegistrationsOfOneNameLetOnlyOneThrough() throws Exception {
    String suffix = UUID.randomUUID().toString().substring(0, 8);
    ExecutorService pool = Executors.newFixedThreadPool(REQUESTS);
    CountDownLatch start = new CountDownLatch(1);
    try {
      List<Future<DockDetails>> results = new ArrayList<>();
      for (int i = 0; i < REQUESTS; i++) {
        // Harbour-x, HARBOUR-X, ...: the same name in other cases
        String name = i % 2 == 0 ? "Harbour-" + suffix : ("Harbour-" + suffix).toUpperCase();
        results.add(
            pool.submit(
                () -> {
                  start.await();
                  return docks.register(name, null, TestDocks.CANAL, 2);
                }));
      }
      start.countDown();

      int registered = 0;
      for (Future<DockDetails> result : results) {
        try {
          result.get();
          registered++;
        } catch (ExecutionException refused) {
          assertThat(refused.getCause()).isInstanceOf(DuplicateDockNameException.class);
        }
      }

      assertThat(registered).isEqualTo(1);
      assertThat(
              docks.findAll().stream()
                  .filter(d -> d.dock().name().equalsIgnoreCase("Harbour-" + suffix)))
          .hasSize(1);
    } finally {
      pool.shutdownNow();
    }
  }
}
