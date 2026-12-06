package pt.ua.tqs.barkito;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.context.ImportTestcontainers;
import org.springframework.context.ApplicationContext;
import pt.ua.tqs.barkito.trips.application.OvertimeWarningJob;

@SpringBootTest
@ImportTestcontainers(PostgresTestcontainer.class)
class BarkitoBackendApplicationIT {

  @Autowired private ApplicationContext context;

  @Test
  void contextLoads() {}

  /**
   * The test contexts share one database and stay cached while others run, so a job left on would
   * warn the trips other tests store, on the real clock (BRK-65).
   */
  @Test
  void theOvertimeWarningJobIsOffInTests() {
    assertThat(context.getBeanNamesForType(OvertimeWarningJob.class)).isEmpty();
  }
}
