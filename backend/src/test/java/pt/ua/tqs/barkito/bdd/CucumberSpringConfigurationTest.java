package pt.ua.tqs.barkito.bdd;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import pt.ua.tqs.barkito.trips.application.OvertimeWarningJob;
import pt.ua.tqs.barkito.trips.application.ReservationExpiryJob;

/**
 * The scenarios run the jobs' checks themselves, at the time they set. A job left on would act on a
 * scenario's data in the background, for example expire its reservation while ScenarioCleanup
 * deletes it, so the next scenario fails on what was left behind.
 */
class CucumberSpringConfigurationTest {

  private static String[] properties() {
    return CucumberSpringConfiguration.class.getAnnotation(SpringBootTest.class).properties();
  }

  @Test
  void theScenariosRunWithTheReservationExpiryJobOff() {
    assertThat(properties()).contains(ReservationExpiryJob.ENABLED + "=false");
  }

  @Test
  void theScenariosRunWithTheOvertimeWarningJobOff() {
    assertThat(properties()).contains(OvertimeWarningJob.ENABLED + "=false");
  }
}
