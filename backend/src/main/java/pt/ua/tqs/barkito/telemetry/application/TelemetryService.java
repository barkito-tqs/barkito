package pt.ua.tqs.barkito.telemetry.application;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.distribution.ValueAtPercentile;
import jakarta.annotation.PostConstruct;
import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.telemetry.port.TelemetrySource;

/**
 * Applies each telemetry payload delivered by the {@link TelemetrySource} to the boat that sent it,
 * and times the lag between the reading and the boat's update ({@value #LAG_METRIC}, for SLO3).
 */
@Service
public class TelemetryService {

  /** Time from the reading's timestamp to the boat's update; its p95 must stay under 2 s (SLO3). */
  static final String LAG_METRIC = "barkito.telemetry.lag";

  /**
   * BRK-1264: the p95 of the lag as a gauge of its own. The in-memory registry creates it for the
   * timer's published percentile, and registering the same id again returns that gauge; the
   * Prometheus registry publishes the percentile in the scrape but creates no such gauge, and this
   * one keeps {@code /actuator/metrics/barkito.telemetry.lag.percentile?tag=phi:0.95} (SLO3)
   * working with any registry.
   */
  static final String LAG_PERCENTILE_METRIC = LAG_METRIC + ".percentile";

  private static final double LAG_PERCENTILE = 0.95;
  private static final String PERCENTILE_TAG = "phi";
  private static final String LAG_BASE_UNIT = "seconds";
  private static final Logger LOG = LoggerFactory.getLogger(TelemetryService.class);

  private final TelemetrySource source;
  private final TelemetryReadingParser parser;
  private final BoatService boats;
  private final Clock clock;
  private final Timer lag;

  public TelemetryService(
      TelemetrySource source,
      TelemetryReadingParser parser,
      BoatService boats,
      MeterRegistry meters,
      Clock clock) {
    this.source = source;
    this.parser = parser;
    this.boats = boats;
    this.clock = clock;
    this.lag = Timer.builder(LAG_METRIC).publishPercentiles(LAG_PERCENTILE).register(meters);
    Gauge.builder(LAG_PERCENTILE_METRIC, lag, timer -> secondsAtPercentile(timer, LAG_PERCENTILE))
        .tag(PERCENTILE_TAG, String.valueOf(LAG_PERCENTILE))
        .baseUnit(LAG_BASE_UNIT)
        .register(meters);
  }

  /**
   * The timer's value in seconds at the given percentile, or NaN if the timer does not publish it.
   */
  static double secondsAtPercentile(Timer timer, double percentile) {
    for (ValueAtPercentile value : timer.takeSnapshot().percentileValues()) {
      if (value.percentile() == percentile) {
        return value.value(TimeUnit.SECONDS);
      }
    }
    return Double.NaN;
  }

  @PostConstruct
  void start() {
    source.subscribe(this::accept);
  }

  /**
   * Parses the payload and records the reading; an invalid payload, an unknown boat or a reading
   * the database refuses (or keeps colliding with other changes of the boat) is logged and dropped,
   * and records no lag.
   */
  void accept(String payload) {
    parser
        .parse(payload)
        .ifPresent(
            reading -> {
              try {
                if (boats.recordStatus(reading.boatCode(), reading.status()).isEmpty()) {
                  LOG.warn("Ignoring telemetry for unknown boat {}", reading.boatCode());
                } else {
                  lag.record(Duration.between(reading.sentAt(), clock.instant()));
                }
              } catch (DataAccessException | TransactionException e) {
                LOG.warn("Dropping the telemetry reading of boat {}", reading.boatCode(), e);
              }
            });
  }
}
