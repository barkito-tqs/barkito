package pt.ua.tqs.barkito.telemetry.application;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.telemetry.port.TelemetrySource;

/**
 * Applies each telemetry payload delivered by the {@link TelemetrySource} to the boat that sent it.
 */
@Service
public class TelemetryService {

  private static final Logger LOG = LoggerFactory.getLogger(TelemetryService.class);

  private final TelemetrySource source;
  private final TelemetryReadingParser parser;
  private final BoatService boats;

  public TelemetryService(
      TelemetrySource source, TelemetryReadingParser parser, BoatService boats) {
    this.source = source;
    this.parser = parser;
    this.boats = boats;
  }

  @PostConstruct
  void start() {
    source.subscribe(this::accept);
  }

  /**
   * Parses the payload and records the reading; an invalid payload, an unknown boat or a reading
   * the database refuses (or keeps colliding with other changes of the boat) is logged and dropped.
   */
  void accept(String payload) {
    parser
        .parse(payload)
        .ifPresent(
            reading -> {
              try {
                if (boats.recordStatus(reading.boatCode(), reading.status()).isEmpty()) {
                  LOG.warn("Ignoring telemetry for unknown boat {}", reading.boatCode());
                }
              } catch (DataAccessException | TransactionException e) {
                LOG.warn("Dropping the telemetry reading of boat {}", reading.boatCode(), e);
              }
            });
  }
}
