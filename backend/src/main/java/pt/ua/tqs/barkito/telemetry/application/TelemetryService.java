package pt.ua.tqs.barkito.telemetry.application;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import jakarta.annotation.PostConstruct;
import java.time.Clock;
import java.time.Duration;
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

  private static final double LAG_PERCENTILE = 0.95;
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
