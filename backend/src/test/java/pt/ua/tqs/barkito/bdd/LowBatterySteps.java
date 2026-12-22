package pt.ua.tqs.barkito.bdd;

import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import pt.ua.tqs.barkito.alerts.models.AlertType;
import pt.ua.tqs.barkito.alerts.models.OperatorAlert;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.repository.BoatRepository;
import pt.ua.tqs.barkito.fleet.repository.DockRepository;
import pt.ua.tqs.barkito.rules.models.RulesOfUse;
import pt.ua.tqs.barkito.telemetry.adapter.simulator.SimulatedTelemetrySource;
import pt.ua.tqs.barkito.trips.models.Trip;
import pt.ua.tqs.barkito.trips.port.LowBatteryNotice;
import pt.ua.tqs.barkito.trips.repository.TripRepository;

/** US-08, BR7: the low-battery warning of the end user and the alert of the operators. */
public class LowBatterySteps {

  @Autowired private BoatRepository boats;

  @Autowired private DockRepository docks;

  @Autowired private TripRepository trips;

  @Autowired private SimulatedTelemetrySource telemetry;

  @Autowired private ScenarioFleet fleet;

  @Autowired private RecordingTripNotifier notifier;

  @Autowired private RecordingAlertChannel alerts;

  private final String subject = "bdd-low-battery-user-" + UUID.randomUUID();

  private List<LowBatteryNotice> warnings() {
    return notifier.lowBattery().stream()
        .filter(sent -> sent.customerId().equals(subject))
        .map(RecordingTripNotifier.SentLowBattery::notice)
        .toList();
  }

  private List<OperatorAlert> alertsAbout(String code) {
    UUID boat = fleet.boat(code);
    return alerts.sent().stream()
        .filter(alert -> alert.type() == AlertType.LOW_BATTERY)
        .filter(alert -> alert.subjectId().equals(boat))
        .toList();
  }

  @Given("an end user is on a trip on the boat {string}")
  public void anEndUserIsOnATrip(String code) {
    Boat boat =
        boats.save(
            Boat.restore(
                UUID.randomUUID(),
                code,
                BoatType.STANDARD,
                fleet.homeDock(),
                BoatState.IN_USE,
                null));
    fleet.boat(code, boat.id());
    trips.save(
        Trip.start(
            subject,
            boat.id(),
            BoatType.STANDARD,
            Instant.now(),
            RulesOfUse.DEFAULT.maxTripMinutes(),
            1));
  }

  @When("telemetry reports the boat {string} on the canal with {int} % battery")
  public void telemetryReportsTheBoatOnTheCanal(String code, int battery) {
    telemetry.publish(ContractTelemetry.onTheCanal(code, battery));
  }

  @Then("the end user is not warned of a low battery")
  public void theEndUserIsNotWarned() {
    assertThat(warnings()).isEmpty();
  }

  @Then(
      "the end user is warned of {int} % battery and sent to the dock {string} with {int} free berths")
  public void theEndUserIsWarned(int battery, String dock, int freeBerths) {
    assertThat(warnings()).hasSize(1);
    LowBatteryNotice warning = warnings().getFirst();
    assertThat(warning.batteryPercent()).isEqualTo(battery);
    assertThat(warning.advice()).isEqualTo(LowBatteryNotice.DockAdvice.NEAREST_WITH_FREE_BERTH);
    assertThat(warning.dock()).isEqualTo(docks.findById(fleet.dock(dock)).orElseThrow().name());
    assertThat(warning.freeBerths()).isEqualTo(freeBerths);
  }

  @Then("the end user has received {int} low-battery warning(s)")
  public void theEndUserHasReceived(int count) {
    assertThat(warnings()).hasSize(count);
  }

  @Then("the operators are not alerted about the boat {string}")
  public void theOperatorsAreNotAlerted(String code) {
    assertThat(alertsAbout(code)).isEmpty();
  }

  @Then("the operators are alerted {string}")
  public void theOperatorsAreAlerted(String message) {
    String code = message.substring(0, message.indexOf(' '));
    assertThat(alertsAbout(code)).extracting(OperatorAlert::message).containsExactly(message);
  }

  @Then("the operators have received {int} alert(s) about the boat {string}")
  public void theOperatorsHaveReceived(int count, String code) {
    assertThat(alertsAbout(code)).hasSize(count);
  }
}
