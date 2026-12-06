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

/**
 * Runs the Gherkin scenarios against the whole application through MockMvc. The clock is one the
 * scenarios can set, and the operator alerts are recorded instead of pushed over WebSocket.
 */
@CucumberContextConfiguration
@SpringBootTest
@ImportTestcontainers(PostgresTestcontainer.class)
@AutoConfigureMockMvc
@Import(CucumberSpringConfiguration.ScenarioClock.class)
public class CucumberSpringConfiguration {

  /** Replaces the application clock and the alert channel. */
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
  }
}
