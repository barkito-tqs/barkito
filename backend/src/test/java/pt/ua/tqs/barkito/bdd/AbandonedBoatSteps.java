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
import pt.ua.tqs.barkito.fleet.models.Berth;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.Dock;
import pt.ua.tqs.barkito.fleet.models.Position;
import pt.ua.tqs.barkito.fleet.repository.BerthRepository;
import pt.ua.tqs.barkito.fleet.repository.BoatRepository;
import pt.ua.tqs.barkito.fleet.repository.DockRepository;
import pt.ua.tqs.barkito.maintenance.models.TicketStatus;
import pt.ua.tqs.barkito.maintenance.models.TicketType;
import pt.ua.tqs.barkito.maintenance.repository.TicketRepository;
import pt.ua.tqs.barkito.payments.models.Payment;
import pt.ua.tqs.barkito.payments.models.PaymentKind;
import pt.ua.tqs.barkito.payments.repository.PaymentRepository;
import pt.ua.tqs.barkito.telemetry.adapter.simulator.SimulatedTelemetrySource;
import pt.ua.tqs.barkito.trips.adapter.simulator.SimulatedBoatControl;
import pt.ua.tqs.barkito.trips.application.TripService;
import pt.ua.tqs.barkito.trips.models.Trip;
import pt.ua.tqs.barkito.trips.models.TripEndReason;
import pt.ua.tqs.barkito.trips.models.TripStatus;
import pt.ua.tqs.barkito.trips.port.AbandonWarningNotice;
import pt.ua.tqs.barkito.trips.port.TripEndedNotice;
import pt.ua.tqs.barkito.trips.repository.TripRepository;

/**
 * US-14, BR15: a boat stationary for 5 minutes warns its end user, and one left still for 10
 * minutes has its trip end as abandoned. The abandoned-boat job is off in the tests, so the
 * scenarios run the check themselves at the time they set, as {@link OvertimeSteps} does for
 * overtime.
 */
public class AbandonedBoatSteps {

  /** Same date as {@link EndTripSteps}, which starts the trips these scenarios ride. */
  private static final LocalDate TODAY = LocalDate.of(2026, 11, 30);

  private static final BigDecimal CENTS_PER_EURO = BigDecimal.valueOf(100);
  private static final int FULL_BATTERY = 80;
  private static final double METRES_PER_DEGREE_LATITUDE = 111_000;

  /** The anchor of the on-the-canal readings, shared with {@link ContractTelemetry}. */
  private static final Position CANAL = new Position(40.64, -8.65);

  @Autowired private TestClock clock;

  @Autowired private ScenarioFleet fleet;

  @Autowired private TripRepository trips;

  @Autowired private BoatRepository boats;

  @Autowired private TicketRepository tickets;

  @Autowired private DockRepository docks;

  @Autowired private BerthRepository berths;

  @Autowired private RecordingTripNotifier notifier;

  @Autowired private SimulatedTelemetrySource telemetry;

  @Autowired private SimulatedBoatControl boatControl;

  @Autowired private TripService tripService;

  @Autowired private PaymentRepository payments;

  private UUID lowestBerth;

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

  private List<AbandonWarningNotice> abandonWarningsFor(UUID tripId) {
    return notifier.abandonWarnings().stream()
        .filter(sent -> sent.notice().tripId().equals(tripId))
        .map(RecordingTripNotifier.SentAbandonWarning::notice)
        .toList();
  }

  private List<TripEndedNotice> tripEndedFor(UUID tripId) {
    return notifier.tripEnded().stream()
        .filter(sent -> sent.notice().tripId().equals(tripId))
        .map(RecordingTripNotifier.SentTripEnded::notice)
        .toList();
  }

  private int amount(UUID tripId, PaymentKind kind) {
    return payments.findByTripIdAndKind(tripId, kind).map(Payment::amountCents).orElse(0);
  }

  /**
   * The check the disabled {@code AbandonedBoatJob} runs: the ids of the trips stationary too long,
   * then the check on each, at the time the scenario sets on the clock. The parts are {@code
   * {word}}, not {@code {int}}, so a leading zero (10:09:59) parses as decimal, not octal.
   */
  @When("the abandoned-boat check runs at {word}:{word}:{word}")
  public void theAbandonedBoatCheckRuns(String hour, String minute, String second) {
    setTime(
        LocalTime.of(Integer.parseInt(hour), Integer.parseInt(minute), Integer.parseInt(second)));
    tripService.tripsStationaryTooLong().forEach(tripService::checkAbandoned);
  }

  @When("telemetry reports the boat {string} on the canal {int} m away at {int}:{int}:{int}")
  public void onTheCanalAway(String code, int metres, int hour, int minute, int second) {
    setTime(LocalTime.of(hour, minute, second));
    Position moved =
        new Position(CANAL.latitude() + metres / METRES_PER_DEGREE_LATITUDE, CANAL.longitude());
    telemetry.publish(message(code, onTheCanal(moved)));
  }

  @Given("the boat's home dock has {int} berth(s) in service")
  public void theBoatsHomeDockHasBerths(int count) {
    UUID dockId = fleet.homeDock();
    for (int number = 1; number <= count; number++) {
      Berth berth = berths.save(new Berth(UUID.randomUUID(), dockId, number, true));
      if (number == 1) {
        lowestBerth = berth.id();
      }
    }
  }

  @When("telemetry reports the boat {string} at its home dock at {int}:{int}:{int}")
  public void atItsHomeDock(String code, int hour, int minute, int second) {
    setTime(LocalTime.of(hour, minute, second));
    Dock dock = docks.findById(fleet.homeDock()).orElseThrow();
    telemetry.publish(message(code, atDock(dock)));
  }

  @Then("the end user is told {int} time(s) that the boat {string} is stationary")
  public void toldStationary(int count, String code) {
    assertThat(abandonWarningsFor(tripOf(code).id())).hasSize(count);
  }

  @Then("the boat {string} is RETURN_REQUIRED with an open RETURN ticket")
  public void theBoatIsReturnRequired(String code) {
    assertThat(boats.findById(fleet.boat(code)))
        .map(Boat::state)
        .contains(BoatState.RETURN_REQUIRED);
    assertThat(
            tickets.findByBoatIdAndTypeAndStatus(
                fleet.boat(code), TicketType.RETURN, TicketStatus.OPEN))
        .isPresent();
  }

  @Then("the end user is told the trip on the boat {string} ended as abandoned")
  public void toldTheTripEndedAsAbandoned(String code) {
    assertThat(tripEndedFor(tripOf(code).id()))
        .singleElement()
        .satisfies(notice -> assertThat(notice.reason()).isEqualTo(TripEndReason.ABANDONED));
  }

  @Then("the deposit pays {bigdecimal} € and {bigdecimal} € is charged to the card")
  public void theDepositPaysAndCharges(BigDecimal captured, BigDecimal charged) {
    UUID tripId = tripOfTheScenario();
    assertThat(amount(tripId, PaymentKind.CAPTURE)).isEqualTo(cents(captured));
    assertThat(amount(tripId, PaymentKind.CHARGE)).isEqualTo(cents(charged));
  }

  @Then(
      "the trip on the boat {string} has ended in the lowest berth at {int}:{int}:{int} with a price of {bigdecimal} €")
  public void endedInTheLowestBerth(
      String code, int hour, int minute, int second, BigDecimal price) {
    Trip trip = tripOf(code);
    assertThat(trip.status()).isEqualTo(TripStatus.ENDED);
    assertThat(trip.endedAt())
        .isEqualTo(TODAY.atTime(hour, minute, second).atZone(clock.getZone()).toInstant());
    assertThat(trip.endBerthId()).isEqualTo(lowestBerth);
    assertThat(trip.priceCents()).isEqualTo(cents(price));
  }

  @Then("the boat {string} is AVAILABLE and the lock command was sent")
  public void theBoatIsAvailableAndLocked(String code) {
    assertThat(boats.findById(fleet.boat(code))).map(Boat::state).contains(BoatState.AVAILABLE);
    assertThat(boatControl.isLocked(code)).isTrue();
  }

  /** The scenario's one trip, for the steps that carry no boat code. */
  private UUID tripOfTheScenario() {
    return trips.findAll().stream()
        .filter(trip -> fleet.hasBoat(trip.boatId()))
        .findFirst()
        .orElseThrow()
        .id();
  }

  private static String message(String boat, String data) {
    return """
        {"schemaVersion":"1.0.0","messageId":"%s","type":"telemetry",
        "timestamp":"2026-11-10T10:00:00Z","fleetId":"barkito","vehicleId":"%s","data":%s}"""
        .formatted(UUID.randomUUID(), boat, data);
  }

  private static String onTheCanal(Position position) {
    return """
        {"batteryPercent":%d,"lockState":"unlocked","position":{"lat":%s,"lon":%s},
        "hubId":null,"faultCode":null}"""
        .formatted(FULL_BATTERY, position.latitude(), position.longitude());
  }

  private static String atDock(Dock dock) {
    return """
        {"batteryPercent":%d,"lockState":"unlocked","position":{"lat":%s,"lon":%s},
        "hubId":"%s","faultCode":null}"""
        .formatted(
            FULL_BATTERY, dock.position().latitude(), dock.position().longitude(), dock.id());
  }
}
