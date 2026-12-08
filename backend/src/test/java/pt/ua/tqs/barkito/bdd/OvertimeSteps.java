package pt.ua.tqs.barkito.bdd;

import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.After;
import io.cucumber.java.Before;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.repository.BoatRepository;
import pt.ua.tqs.barkito.trips.application.TripService;
import pt.ua.tqs.barkito.trips.models.OvertimeWarning;
import pt.ua.tqs.barkito.trips.models.Trip;
import pt.ua.tqs.barkito.trips.port.OvertimeWarningNotice;
import pt.ua.tqs.barkito.trips.repository.TripRepository;

/**
 * Steps for the warnings of overtime.feature (BRK-65, BR12). The trip is stored directly, and the
 * check the scheduled job runs is called at the time the scenario sets on the clock.
 */
public class OvertimeSteps {

  private static final LocalDate TODAY = LocalDate.of(2026, 12, 1);
  private static final BigDecimal CENTS_PER_EURO = BigDecimal.valueOf(100);

  @Autowired private BoatRepository boats;

  @Autowired private TripRepository tripRepository;

  @Autowired private TripService trips;

  @Autowired private RecordingTripNotifier notifier;

  @Autowired private TestClock clock;

  @Autowired private ScenarioFleet fleet;

  private final String subject = "bdd-overtime-user-" + UUID.randomUUID();
  private Trip trip;

  @Before
  public void forgetTheNoticesOfOtherScenarios() {
    notifier.clear();
  }

  @After
  public void resetTheClock() {
    clock.reset();
  }

  private Instant at(int hour, int minute, int second) {
    return TODAY.atTime(hour, minute, second).atZone(clock.getZone()).toInstant();
  }

  private List<OvertimeWarningNotice> received() {
    return notifier.sent().stream()
        .filter(sent -> sent.customerId().equals(subject))
        .map(RecordingTripNotifier.Sent::notice)
        .toList();
  }

  @Given(
      "an end user started a trip on a {word} boat with a maximum of {int} minutes at {int}:{int}")
  public void anEndUserStartedATrip(String type, int maxMinutes, int hour, int minute) {
    BoatType boatType = BoatType.valueOf(type);
    String code = "OT-" + UUID.randomUUID().toString().substring(0, 8);
    Boat boat =
        boats.save(
            Boat.restore(
                UUID.randomUUID(), code, boatType, fleet.homeDock(), BoatState.IN_USE, null));
    trip =
        tripRepository.save(
            Trip.start(subject, boat.id(), boatType, at(hour, minute, 0), maxMinutes, 1));
  }

  @When("the trips are checked for overtime warnings at {int}:{int}:{int}")
  public void theTripsAreChecked(int hour, int minute, int second) {
    clock.set(at(hour, minute, second));
    trips.tripsAwaitingWarning().forEach(trips::warnOvertime);
  }

  @Then("the end user has received no overtime warning")
  public void noWarning() {
    assertThat(received()).isEmpty();
  }

  @Then("the end user has received {int} overtime warning(s)")
  public void warnings(int count) {
    assertThat(received()).hasSize(count);
  }

  @Then("the end user has received the {word} warning, with overtime at {bigdecimal} € per minute")
  public void theWarning(String type, BigDecimal perMinute) {
    assertThat(received()).isNotEmpty();
    OvertimeWarningNotice last = received().getLast();
    assertThat(last.type()).isEqualTo(OvertimeWarning.valueOf(type));
    assertThat(last.tripId()).isEqualTo(trip.id());
    assertThat(last.maxMinutes()).isEqualTo(trip.maxMinutes());
    assertThat(BigDecimal.valueOf(last.overtimeCentsPerMinute()).divide(CENTS_PER_EURO))
        .isEqualByComparingTo(perMinute);
  }
}
