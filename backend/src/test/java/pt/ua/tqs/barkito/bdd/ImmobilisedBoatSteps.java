package pt.ua.tqs.barkito.bdd;

import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.models.Position;
import pt.ua.tqs.barkito.fleet.repository.BoatRepository;
import pt.ua.tqs.barkito.maintenance.models.TicketStatus;
import pt.ua.tqs.barkito.maintenance.models.TicketType;
import pt.ua.tqs.barkito.maintenance.repository.TicketRepository;
import pt.ua.tqs.barkito.telemetry.adapter.simulator.SimulatedTelemetrySource;
import pt.ua.tqs.barkito.trips.models.Trip;
import pt.ua.tqs.barkito.trips.models.TripEndReason;
import pt.ua.tqs.barkito.trips.models.TripStatus;
import pt.ua.tqs.barkito.trips.port.TripEndedNotice;
import pt.ua.tqs.barkito.trips.repository.TripRepository;

/**
 * US-15, BR16: empty battery or a fault on the canal ends the trip, and the boat waits for a tow.
 */
public class ImmobilisedBoatSteps {

  private static final BigDecimal CENTS_PER_EURO = BigDecimal.valueOf(100);
  private static final LocalDate TODAY = LocalDate.of(2026, 11, 30);

  @Autowired private TestClock clock;

  @Autowired private ScenarioFleet fleet;

  @Autowired private TripRepository trips;

  @Autowired private BoatRepository boats;

  @Autowired private TicketRepository tickets;

  @Autowired private RecordingTripNotifier notifier;

  @Autowired private SimulatedTelemetrySource telemetry;

  private void setTime(LocalTime time) {
    clock.set(TODAY.atTime(time).atZone(clock.getZone()).toInstant());
  }

  private static int cents(BigDecimal euros) {
    return euros.multiply(CENTS_PER_EURO).intValueExact();
  }

  /** The scenario's trip on the boat: the one trip whose boat id is this scenario's boat. */
  private Trip tripOf(String code) {
    UUID boatId = fleet.boat(code);
    return trips.findAll().stream()
        .filter(trip -> trip.boatId().equals(boatId))
        .findFirst()
        .orElseThrow();
  }

  private List<TripEndedNotice> noticesFor(UUID tripId) {
    return notifier.tripEnded().stream()
        .filter(sent -> sent.notice().tripId().equals(tripId))
        .map(RecordingTripNotifier.SentTripEnded::notice)
        .toList();
  }

  @When(
      "telemetry reports the boat {string} on the canal with {int} % battery at {int}:{int}:{int}")
  public void onTheCanalAt(String code, int battery, int hour, int minute, int second) {
    setTime(LocalTime.of(hour, minute, second));
    telemetry.publish(ContractTelemetry.onTheCanal(code, battery));
  }

  @When(
      "telemetry reports the boat {string} on the canal with {int} % battery and the fault {string} at {int}:{int}:{int}")
  public void onTheCanalWithFaultAt(
      String code, int battery, String fault, int hour, int minute, int second) {
    setTime(LocalTime.of(hour, minute, second));
    telemetry.publish(ContractTelemetry.onTheCanal(code, battery, fault));
  }

  @When(
      "telemetry reports the boat {string} at its home dock with {int} % battery at {int}:{int}:{int}")
  public void atItsHomeDockAt(String code, int battery, int hour, int minute, int second) {
    setTime(LocalTime.of(hour, minute, second));
    telemetry.publish(ContractTelemetry.atDock(code, battery, false, fleet.homeDock(), null));
  }

  @Given("the boat {string} is RETURN_REQUIRED on the canal")
  public void returnRequiredOnTheCanal(String code) {
    BoatStatus onTheCanal =
        new BoatStatus(50, null, new Position(40.64, -8.65), false, false, List.of());
    Boat boat =
        boats.save(
            Boat.restore(
                UUID.randomUUID(),
                code,
                BoatType.STANDARD,
                fleet.homeDock(),
                BoatState.RETURN_REQUIRED,
                onTheCanal));
    fleet.boat(code, boat.id());
  }

  @Then(
      "the trip on the boat {string} has ended at {int}:{int}:{int} with no berth and a price of {bigdecimal} €")
  public void theTripHasEnded(String code, int hour, int minute, int second, BigDecimal price) {
    Trip trip = tripOf(code);
    assertThat(trip.status()).isEqualTo(TripStatus.ENDED);
    assertThat(trip.endedAt())
        .isEqualTo(TODAY.atTime(hour, minute, second).atZone(clock.getZone()).toInstant());
    assertThat(trip.endBerthId()).isNull();
    assertThat(trip.priceCents()).isEqualTo(cents(price));
  }

  @Then("the trip on the boat {string} is still in progress and the boat IN_USE")
  public void theTripIsStillInProgress(String code) {
    assertThat(tripOf(code).status()).isEqualTo(TripStatus.IN_PROGRESS);
    assertThat(boats.findById(fleet.boat(code))).map(Boat::state).contains(BoatState.IN_USE);
  }

  @Then("the boat {string} is TOW_REQUIRED with an open TOW ticket")
  public void theBoatIsTowRequired(String code) {
    assertThat(boats.findById(fleet.boat(code))).map(Boat::state).contains(BoatState.TOW_REQUIRED);
    assertThat(
            tickets.findByBoatIdAndTypeAndStatus(
                fleet.boat(code), TicketType.TOW, TicketStatus.OPEN))
        .isPresent();
  }

  @Then(
      "the end user is told the trip on the boat {string} ended because the battery is empty, for {bigdecimal} €")
  public void toldTheBatteryIsEmpty(String code, BigDecimal price) {
    assertThat(noticesFor(tripOf(code).id()))
        .singleElement()
        .satisfies(
            notice -> {
              assertThat(notice.reason()).isEqualTo(TripEndReason.BATTERY_EMPTY);
              assertThat(notice.priceCents()).isEqualTo(cents(price));
            });
  }

  @Then(
      "the end user is told the trip on the boat {string} ended because the boat broke down, for {bigdecimal} €")
  public void toldTheBoatBrokeDown(String code, BigDecimal price) {
    assertThat(noticesFor(tripOf(code).id()))
        .singleElement()
        .satisfies(
            notice -> {
              assertThat(notice.reason()).isEqualTo(TripEndReason.BOAT_FAULT);
              assertThat(notice.priceCents()).isEqualTo(cents(price));
            });
  }

  @Then("the end user is told once that the trip on the boat {string} ended")
  public void toldOnce(String code) {
    assertThat(noticesFor(tripOf(code).id())).hasSize(1);
  }
}
