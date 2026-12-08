package pt.ua.tqs.barkito.telemetry.application;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.Position;
import pt.ua.tqs.barkito.telemetry.models.TelemetryReading;
import tools.jackson.databind.ObjectMapper;

/** Readings in the format of the fleet telemetry contract (o-reis/tqs-telemetry-simulator). */
@ExtendWith(OutputCaptureExtension.class)
@Requirement("BRK-45")
class TelemetryReadingParserTest {

  private static final UUID DOCK = UUID.fromString("d0c0a000-0000-4000-8000-000000000001");

  private static final Instant SENT_AT = Instant.parse("2026-11-10T10:00:00Z");

  private final TelemetryReadingParser parser = new TelemetryReadingParser(new ObjectMapper());

  @Test
  void parsesAReadingOfABoatLockedAtADock() {
    String payload =
        message(
            "1.0.0",
            "BK-T01",
            """
            {"batteryPercent":78,"lockState":"locked","position":{"lat":40.6405,"lon":-8.6538},
            "hubId":"d0c0a000-0000-4000-8000-000000000001","faultCode":null,"speedKmh":0}""");

    Optional<TelemetryReading> reading = parser.parse(payload);

    assertThat(reading)
        .contains(
            new TelemetryReading(
                "BK-T01",
                SENT_AT,
                new BoatStatus(78, DOCK, new Position(40.6405, -8.6538), true, true, List.of())));
  }

  @Test
  void parsesAReadingOfABoatOnTheCanal() {
    String payload =
        message(
            "1.0.0",
            "BK-T01",
            """
            {"batteryPercent":74,"lockState":"unlocked","position":{"lat":40.6412,"lon":-8.6501},
            "hubId":null,"faultCode":null,"speedKmh":5.8}""");

    Optional<TelemetryReading> reading = parser.parse(payload);

    assertThat(reading)
        .contains(
            new TelemetryReading(
                "BK-T01",
                SENT_AT,
                new BoatStatus(74, null, new Position(40.6412, -8.6501), false, false, List.of())));
  }

  @Test
  void aFaultCodeBecomesTheOnlyFaultAndAMissingPositionStaysUnknown() {
    String payload =
        message(
            "1.0.0",
            "BK-T01",
            """
            {"batteryPercent":12,"lockState":"locked","position":null,
            "hubId":"d0c0a000-0000-4000-8000-000000000001","faultCode":"BRAKE_WEAR"}""");

    Optional<TelemetryReading> reading = parser.parse(payload);

    assertThat(reading)
        .contains(
            new TelemetryReading(
                "BK-T01",
                SENT_AT,
                new BoatStatus(12, DOCK, null, true, true, List.of("BRAKE_WEAR"))));
  }

  /** SLO3 measures the lag from the moment the boat sent the reading, the envelope's timestamp. */
  @Test
  void aReadingCarriesTheInstantTheBoatSentIt() {
    assertThat(parser.parse(atDock("locked", "50")))
        .map(TelemetryReading::sentAt)
        .contains(SENT_AT);
  }

  /** BR5: a battery just under the minimum must never count as the minimum. */
  @ParameterizedTest
  @CsvSource({"29.9, 29", "30, 30", "0.4, 0", "100, 100"})
  void roundsTheBatteryDown(String reported, int recorded) {
    String payload = atDock("locked", reported);

    assertThat(parser.parse(payload))
        .map(reading -> reading.status().batteryPercent())
        .contains(recorded);
  }

  /** The contract has no charger field: the simulator charges a boat parked and locked at a hub. */
  @ParameterizedTest
  @CsvSource({
    "locked,   d0c0a000-0000-4000-8000-000000000001, true",
    "unlocked, d0c0a000-0000-4000-8000-000000000001, false",
    "locked,   ,                                     false"
  })
  void aBoatIsPluggedInOnlyWhenLockedAtADock(String lockState, String hubId, boolean pluggedIn) {
    String hub = hubId == null ? "null" : "\"%s\"".formatted(hubId);
    String payload =
        message(
            "1.0.0",
            "BK-T01",
            """
            {"batteryPercent":50,"lockState":"%s","position":{"lat":40.64,"lon":-8.65},
            "hubId":%s,"faultCode":null}"""
                .formatted(lockState, hub));

    assertThat(parser.parse(payload))
        .map(reading -> reading.status().pluggedIn())
        .contains(pluggedIn);
  }

  /** Tolerant reader: a newer minor version may add fields this version does not know. */
  @Test
  void acceptsANewerMinorVersionWithUnknownFields() {
    String payload =
        message(
            "1.4.2",
            "BK-T01",
            """
            {"batteryPercent":50,"lockState":"locked","position":null,
            "hubId":"d0c0a000-0000-4000-8000-000000000001","faultCode":null,"cabinTemperature":21}""");

    assertThat(parser.parse(payload)).isPresent();
  }

  @ParameterizedTest
  @MethodSource("invalidContractExamples")
  void rejectsEveryInvalidExampleOfTheContract(String payload, CapturedOutput output) {
    assertThat(parser.parse(payload)).isEmpty();
    assertThat(output).contains("Rejected telemetry reading");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "",
        "not json",
        "null",
        "[]",
        // another major version of the contract
        """
        {"schemaVersion":"2.0.0","messageId":"7d9f2c4e-3b1a-4e55-9a60-0c1f8f6b1a01","type":"telemetry",
        "timestamp":"2026-11-10T10:00:00Z","fleetId":"barkito","vehicleId":"BK-T01",
        "data":{"batteryPercent":50,"lockState":"locked","position":null,
        "hubId":"d0c0a000-0000-4000-8000-000000000001","faultCode":null}}""",
        // a hub that is not a Barkito dock id
        """
        {"schemaVersion":"1.0.0","messageId":"7d9f2c4e-3b1a-4e55-9a60-0c1f8f6b1a01","type":"telemetry",
        "timestamp":"2026-11-10T10:00:00Z","fleetId":"barkito","vehicleId":"BK-T01",
        "data":{"batteryPercent":50,"lockState":"locked","position":null,"hubId":"hub-03","faultCode":null}}"""
      })
  void rejectsAReadingBarkitoCannotUse(String payload, CapturedOutput output) {
    assertThat(parser.parse(payload)).isEmpty();
    assertThat(output).contains("Rejected telemetry reading");
  }

  static Stream<String> invalidContractExamples() throws IOException {
    try (Stream<Path> files = Files.list(Path.of("src/test/resources/contract/invalid"))) {
      return files.sorted().map(TelemetryReadingParserTest::read).toList().stream();
    }
  }

  private static String read(Path file) {
    try {
      return Files.readString(file);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static String atDock(String lockState, String battery) {
    return message(
        "1.0.0",
        "BK-T01",
        """
        {"batteryPercent":%s,"lockState":"%s","position":null,
        "hubId":"d0c0a000-0000-4000-8000-000000000001","faultCode":null}"""
            .formatted(battery, lockState));
  }

  private static String message(String schemaVersion, String vehicleId, String data) {
    return """
        {"schemaVersion":"%s","messageId":"7d9f2c4e-3b1a-4e55-9a60-0c1f8f6b1a01","type":"telemetry",
        "timestamp":"2026-11-10T10:00:00Z","fleetId":"barkito","vehicleId":"%s","data":%s}"""
        .formatted(schemaVersion, vehicleId, data);
  }
}
