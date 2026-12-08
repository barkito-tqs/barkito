package pt.ua.tqs.barkito.telemetry.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.UnexpectedRollbackException;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.telemetry.models.TelemetryReading;
import pt.ua.tqs.barkito.telemetry.port.TelemetrySource;

@ExtendWith(OutputCaptureExtension.class)
@Requirement("BRK-45")
class TelemetryServiceTest {

  private static final Instant SENT_AT = Instant.parse("2026-11-10T10:00:00Z");
  private static final Instant APPLIED_AT = Instant.parse("2026-11-10T10:00:01.500Z");
  private static final String LAG_METRIC = "barkito.telemetry.lag";
  private static final double MEDIAN = 0.5;
  private static final double P95 = 0.95;
  private static final long RECORDED_MILLIS = 1500;
  private static final String PAYLOAD = "{\"boat\":\"B-16\"}";
  private static final BoatStatus STATUS = new BoatStatus(64, null, null, true, true, List.of());

  private final TelemetrySource source = mock(TelemetrySource.class);
  private final TelemetryReadingParser parser = mock(TelemetryReadingParser.class);
  private final BoatService boats = mock(BoatService.class);
  private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
  private final Clock clock = Clock.fixed(APPLIED_AT, ZoneOffset.UTC);
  private final TelemetryService service =
      new TelemetryService(source, parser, boats, meters, clock);

  @Test
  @SuppressWarnings("unchecked")
  void startSubscribesToTheSource() {
    when(parser.parse(PAYLOAD))
        .thenReturn(Optional.of(new TelemetryReading("B-16", SENT_AT, STATUS)));
    when(boats.recordStatus("B-16", STATUS)).thenReturn(Optional.of(mock(Boat.class)));
    ArgumentCaptor<Consumer<String>> subscriber = ArgumentCaptor.forClass(Consumer.class);

    service.start();
    verify(source).subscribe(subscriber.capture());
    subscriber.getValue().accept(PAYLOAD);

    verify(boats).recordStatus("B-16", STATUS);
  }

  @Test
  void anUnknownBoatIsIgnoredAndLogged(CapturedOutput output) {
    when(parser.parse(PAYLOAD))
        .thenReturn(Optional.of(new TelemetryReading("B-99", SENT_AT, STATUS)));
    when(boats.recordStatus("B-99", STATUS)).thenReturn(Optional.empty());

    service.accept(PAYLOAD);

    assertThat(output).contains("Ignoring telemetry for unknown boat").contains("B-99");
  }

  @Test
  void aReadingTheDatabaseRefusesIsDroppedAndLogged(CapturedOutput output) {
    when(parser.parse(PAYLOAD))
        .thenReturn(Optional.of(new TelemetryReading("B-16", SENT_AT, STATUS)));
    when(boats.recordStatus("B-16", STATUS)).thenThrow(new DataIntegrityViolationException("x"));

    assertThatCode(() -> service.accept(PAYLOAD)).doesNotThrowAnyException();

    assertThat(output).contains("Dropping the telemetry reading").contains("B-16");
  }

  @Test
  void aReadingWhoseTransactionIsRolledBackIsDroppedAndLogged(CapturedOutput output) {
    when(parser.parse(PAYLOAD))
        .thenReturn(Optional.of(new TelemetryReading("B-16", SENT_AT, STATUS)));
    when(boats.recordStatus("B-16", STATUS)).thenThrow(new UnexpectedRollbackException("x"));

    assertThatCode(() -> service.accept(PAYLOAD)).doesNotThrowAnyException();

    assertThat(output).contains("Dropping the telemetry reading").contains("B-16");
  }

  @Test
  void anInvalidPayloadSavesNothing() {
    when(parser.parse("nonsense")).thenReturn(Optional.empty());

    service.accept("nonsense");

    verify(boats, never()).recordStatus(any(), any());
  }

  /** SLO3: the lag runs from the reading's envelope timestamp to the moment the boat is saved. */
  @Test
  void aSavedReadingRecordsTheLagBetweenItsTimestampAndNow() {
    when(parser.parse(PAYLOAD))
        .thenReturn(Optional.of(new TelemetryReading("B-16", SENT_AT, STATUS)));
    when(boats.recordStatus("B-16", STATUS)).thenReturn(Optional.of(mock(Boat.class)));

    service.accept(PAYLOAD);

    Timer lag = meters.get(LAG_METRIC).timer();
    assertThat(lag.count()).isEqualTo(1);
    assertThat(lag.totalTime(TimeUnit.MILLISECONDS)).isEqualTo(Duration.ofMillis(1500).toMillis());
  }

  @Test
  void anUnknownBoatRecordsNoLag() {
    when(parser.parse(PAYLOAD))
        .thenReturn(Optional.of(new TelemetryReading("B-99", SENT_AT, STATUS)));
    when(boats.recordStatus("B-99", STATUS)).thenReturn(Optional.empty());

    service.accept(PAYLOAD);

    assertThat(meters.get(LAG_METRIC).timer().count()).isZero();
  }

  @Test
  void aReadingTheDatabaseRefusesRecordsNoLag() {
    when(parser.parse(PAYLOAD))
        .thenReturn(Optional.of(new TelemetryReading("B-16", SENT_AT, STATUS)));
    when(boats.recordStatus("B-16", STATUS)).thenThrow(new DataIntegrityViolationException("x"));

    service.accept(PAYLOAD);

    assertThat(meters.get(LAG_METRIC).timer().count()).isZero();
  }

  @Test
  void anInvalidPayloadRecordsNoLag() {
    when(parser.parse("nonsense")).thenReturn(Optional.empty());

    service.accept("nonsense");

    assertThat(meters.get(LAG_METRIC).timer().count()).isZero();
  }

  /**
   * BRK-1264: the Prometheus registry creates no percentile gauge for the timer, so the service
   * registers the p95 itself, for {@code /actuator/metrics} (SLO3).
   */
  @Test
  void theP95OfTheLagIsAGaugeEvenWithThePrometheusRegistry() {
    PrometheusMeterRegistry prometheus = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
    TelemetryService prometheusService =
        new TelemetryService(source, parser, boats, prometheus, clock);
    when(parser.parse(PAYLOAD))
        .thenReturn(Optional.of(new TelemetryReading("B-16", SENT_AT, STATUS)));
    when(boats.recordStatus("B-16", STATUS)).thenReturn(Optional.of(mock(Boat.class)));

    prometheusService.accept(PAYLOAD);

    Gauge p95 = prometheus.get(TelemetryService.LAG_PERCENTILE_METRIC).tag("phi", "0.95").gauge();
    assertThat(p95.value()).isPositive();
  }

  @Test
  void secondsAtPercentileFindsThePercentileAmongSeveralPublished() {
    Timer timer =
        Timer.builder("test.lag")
            .publishPercentiles(MEDIAN, P95)
            .register(new SimpleMeterRegistry());
    timer.record(Duration.ofMillis(RECORDED_MILLIS));

    assertThat(TelemetryService.secondsAtPercentile(timer, P95)).isPositive();
  }

  @Test
  void secondsAtPercentileIsNaNWhenTheTimerDoesNotPublishIt() {
    Timer timer = Timer.builder("test.lag").register(new SimpleMeterRegistry());
    timer.record(Duration.ofMillis(RECORDED_MILLIS));

    assertThat(TelemetryService.secondsAtPercentile(timer, P95)).isNaN();
  }
}
