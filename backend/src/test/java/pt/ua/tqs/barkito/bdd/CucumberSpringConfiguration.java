package pt.ua.tqs.barkito.bdd;

import io.cucumber.spring.CucumberContextConfiguration;
import java.time.ZoneId;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.context.ImportTestcontainers;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import pt.ua.tqs.barkito.PostgresTestcontainer;
import pt.ua.tqs.barkito.reporting.StubMetricsSource;
import pt.ua.tqs.barkito.trips.adapter.simulator.SimulatedBoatControl;
import pt.ua.tqs.barkito.trips.application.OvertimeWarningJob;
import pt.ua.tqs.barkito.trips.application.ReservationExpiryJob;

/**
 * Runs the Gherkin scenarios against the whole application through MockMvc. The clock is one the
 * scenarios can set, and the operator alerts and the end users' notices are recorded instead of
 * pushed over WebSocket, and the boat commands are recorded. The metrics store is a stub. The
 * overtime warning and reservation expiry jobs are off: the scenarios run their checks themselves,
 * at the time they set, and a job running in the background would act on a scenario's data while
 * ScenarioCleanup deletes it.
 */
@CucumberContextConfiguration
@SpringBootTest(
    properties = {OvertimeWarningJob.ENABLED + "=false", ReservationExpiryJob.ENABLED + "=false"})
@ImportTestcontainers(PostgresTestcontainer.class)
@AutoConfigureMockMvc
@Import(CucumberSpringConfiguration.ScenarioClock.class)
public class CucumberSpringConfiguration {

  /**
   * Replaces the application clock, the alert channel, the trip notifier, the boat control and the
   * metrics store.
   */
  @TestConfiguration
  static class ScenarioClock {

    @Bean
    @Primary
    TestClock testClock() {
      return new TestClock(ZoneId.of("Europe/Lisbon"));
    }

    @Bean
    @Primary
    RecordingAlertChannel recordingAlertChannel() {
      return new RecordingAlertChannel();
    }

    @Bean
    @Primary
    RecordingTripNotifier recordingTripNotifier() {
      return new RecordingTripNotifier();
    }

    @Bean
    @Primary
    ScenarioBoatControl scenarioBoatControl(SimulatedBoatControl boats) {
      return new ScenarioBoatControl(boats);
    }

    @Bean
    @Primary
    StubMetricsSource stubMetricsSource() {
      return new StubMetricsSource();
    }
  }
}
