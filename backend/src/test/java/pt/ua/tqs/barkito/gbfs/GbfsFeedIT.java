package pt.ua.tqs.barkito.gbfs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.startsWith;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.networknt.schema.Error;
import com.networknt.schema.InputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Value;
import pt.ua.tqs.barkito.ApiIntegrationTest;

/**
 * US-37, practice T9: the contract test of the public GBFS feed. Every file is validated against
 * the official GBFS v3.0 JSON schemas, copied unchanged to {@code schemas/gbfs/v3.0} from
 * MobilityData/gbfs-json-schema at commit c951bf709d2f5bc6d001033199e1af4670884253.
 */
@Requirement("BRK-79")
class GbfsFeedIT extends ApiIntegrationTest {

  private static final String FEED = "/api/v1/gbfs/";
  private static final SchemaRegistry SCHEMAS =
      SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_7);

  @Value("${local.server.port}")
  private int port;

  @ParameterizedTest
  @ValueSource(
      strings = {
        "gbfs",
        "system_information",
        "vehicle_types",
        "station_information",
        "station_status",
        "system_pricing_plans"
      })
  void everyFileIsValidAgainstTheOfficialSchema(String file) {
    registerDock();
    String body =
        anonymous().get(FEED + file + ".json").then().statusCode(200).extract().asString();

    Schema schema =
        SCHEMAS.getSchema(SchemaLocation.of("classpath:schemas/gbfs/v3.0/" + file + ".json"));
    List<Error> errors =
        schema.validate(
            body,
            InputFormat.JSON,
            context -> context.executionConfig(config -> config.formatAssertionsEnabled(true)));

    assertThat(errors).as(body).isEmpty();
  }

  @Test
  void aBookableBoatShowsUpAtItsDock() {
    UUID dock = registerDock();
    String code = newBoatCode();
    UUID boat = registerBoat(code, dock);
    reportPluggedInAt(code, dock);
    activate(boat, berthOf(dock)).statusCode(200);

    Map<String, Object> station =
        anonymous()
            .get(FEED + "station_status.json")
            .then()
            .statusCode(200)
            .extract()
            .path("data.stations.find { it.station_id == '%s' }".formatted(dock));

    assertThat(station)
        .containsEntry("num_vehicles_available", 1)
        .containsEntry("num_docks_available", 0)
        .containsEntry("is_renting", true)
        .containsEntry("is_returning", false);
  }

  @Test
  void theDiscoveryLinksEveryFileByAbsoluteUrl() {
    anonymous()
        .get(FEED + "gbfs.json")
        .then()
        .statusCode(200)
        .body("data.feeds.url", everyItem(startsWith("http://localhost:" + port + FEED)));
    List<String> names =
        anonymous().get(FEED + "gbfs.json").then().extract().path("data.feeds.name");
    assertThat(names)
        .containsExactlyInAnyOrder(
            "gbfs",
            "system_information",
            "vehicle_types",
            "station_information",
            "station_status",
            "system_pricing_plans");
  }

  /** Behind nginx, the links name the address people open, not the backend container. */
  @Test
  void theDiscoveryLinksTheForwardedAddress() {
    anonymous()
        .header("X-Forwarded-Proto", "https")
        .header("X-Forwarded-Host", "example.org")
        .get(FEED + "gbfs.json")
        .then()
        .statusCode(200)
        .body("data.feeds.url", everyItem(startsWith("https://example.org" + FEED)));
  }
}
