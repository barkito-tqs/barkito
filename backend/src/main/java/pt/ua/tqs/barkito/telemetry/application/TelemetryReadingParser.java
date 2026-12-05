package pt.ua.tqs.barkito.telemetry.application;

import com.networknt.schema.Error;
import com.networknt.schema.InputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.Position;
import pt.ua.tqs.barkito.telemetry.models.TelemetryReading;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Turns a {@code telemetry} message of the fleet telemetry contract into a {@link
 * TelemetryReading}, rejecting it when it breaks the contract's JSON Schema, follows another major
 * version of the contract or names a hub that is not a dock id.
 *
 * <p>The contract speaks of vehicles and hubs; a vehicle is a boat, addressed by its boat code, and
 * a hub is a dock, addressed by its id. The contract has no charger field: the simulator charges a
 * boat that is locked at a hub, so that is when a boat counts as plugged in.
 */
@Component
public class TelemetryReadingParser {

  private static final Logger LOG = LoggerFactory.getLogger(TelemetryReadingParser.class);
  private static final String CONTRACT_ID_PREFIX = "https://fleet-telemetry-contract.example/v1/";
  private static final String CONTRACT_SCHEMAS = "classpath:schemas/contract/";
  private static final String TELEMETRY_SCHEMA = CONTRACT_ID_PREFIX + "telemetry.schema.json";
  private static final String SUPPORTED_MAJOR_VERSION = "1";
  private static final String LOCKED = "locked";

  private final ObjectMapper objectMapper;
  private final Schema schema;

  public TelemetryReadingParser(ObjectMapper objectMapper) {
    this.objectMapper = objectMapper;
    this.schema =
        SchemaRegistry.withDefaultDialect(
                SpecificationVersion.DRAFT_2020_12,
                registry ->
                    registry.schemaIdResolvers(
                        resolvers -> resolvers.mapPrefix(CONTRACT_ID_PREFIX, CONTRACT_SCHEMAS)))
            .getSchema(SchemaLocation.of(TELEMETRY_SCHEMA));
    this.schema.initializeValidators();
  }

  /**
   * The reading, or empty (after logging a warning) when the payload is not a reading Barkito can
   * use. Never throws.
   */
  public Optional<TelemetryReading> parse(String payload) {
    try {
      List<Error> errors =
          schema.validate(
              payload,
              InputFormat.JSON,
              context -> context.executionConfig(config -> config.formatAssertionsEnabled(true)));
      if (!errors.isEmpty()) {
        LOG.warn("Rejected telemetry reading: {}", errors);
        return Optional.empty();
      }
      JsonNode message = objectMapper.readTree(payload);
      String version = message.get("schemaVersion").asString();
      if (!version.startsWith(SUPPORTED_MAJOR_VERSION + ".")) {
        LOG.warn("Rejected telemetry reading: contract version {} is not supported", version);
        return Optional.empty();
      }
      return Optional.of(toReading(message));
    } catch (RuntimeException e) {
      LOG.warn("Rejected telemetry reading: {}", e.getMessage());
      return Optional.empty();
    }
  }

  private TelemetryReading toReading(JsonNode message) {
    JsonNode data = message.get("data");
    JsonNode hub = data.get("hubId");
    JsonNode position = data.get("position");
    JsonNode fault = data.get("faultCode");
    UUID dockId = hub.isNull() ? null : UUID.fromString(hub.asString());
    boolean locked = LOCKED.equals(data.get("lockState").asString());
    BoatStatus status =
        new BoatStatus(
            (int) Math.floor(data.get("batteryPercent").asDouble()),
            dockId,
            position.isNull()
                ? null
                : new Position(position.get("lat").asDouble(), position.get("lon").asDouble()),
            locked,
            locked && dockId != null,
            fault.isNull() ? List.of() : List.of(fault.asString()));
    return new TelemetryReading(
        message.get("vehicleId").asString(),
        Instant.parse(message.get("timestamp").asString()),
        status);
  }
}
