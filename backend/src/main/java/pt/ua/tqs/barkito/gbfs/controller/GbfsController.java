package pt.ua.tqs.barkito.gbfs.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.gbfs.application.GbfsFeedService;
import pt.ua.tqs.barkito.gbfs.application.StationAvailability;
import pt.ua.tqs.barkito.gbfs.controller.GbfsFiles.Discovery;
import pt.ua.tqs.barkito.gbfs.controller.GbfsFiles.Feed;
import pt.ua.tqs.barkito.gbfs.controller.GbfsFiles.File;
import pt.ua.tqs.barkito.gbfs.controller.GbfsFiles.LocalizedString;
import pt.ua.tqs.barkito.gbfs.controller.GbfsFiles.MinuteRate;
import pt.ua.tqs.barkito.gbfs.controller.GbfsFiles.PricingPlan;
import pt.ua.tqs.barkito.gbfs.controller.GbfsFiles.PricingPlans;
import pt.ua.tqs.barkito.gbfs.controller.GbfsFiles.Station;
import pt.ua.tqs.barkito.gbfs.controller.GbfsFiles.StationInformation;
import pt.ua.tqs.barkito.gbfs.controller.GbfsFiles.StationState;
import pt.ua.tqs.barkito.gbfs.controller.GbfsFiles.StationStatus;
import pt.ua.tqs.barkito.gbfs.controller.GbfsFiles.SystemInformation;
import pt.ua.tqs.barkito.gbfs.controller.GbfsFiles.VehicleType;
import pt.ua.tqs.barkito.gbfs.controller.GbfsFiles.VehicleTypeCount;
import pt.ua.tqs.barkito.gbfs.controller.GbfsFiles.VehicleTypes;
import pt.ua.tqs.barkito.rules.models.OperatingHours;

/**
 * The public GBFS v3.0 feed of the fleet (US-37): the docks as stations, with the bookable boats
 * and free berths of each, and the price of a trip of each boat type. Open to everyone.
 */
@RestController
@RequestMapping(GbfsController.PATH)
@Tag(name = "GBFS", description = "Public GBFS v3.0 feed of the fleet")
public class GbfsController {

  static final String PATH = "/api/v1/gbfs";

  /** The GBFS version the files follow. */
  private static final String VERSION = "3.0";

  /** Seconds a consumer may keep a file; telemetry updates the boats about this often. */
  private static final int TTL_SECONDS = 60;

  /** The id other apps know Barkito by. */
  private static final String SYSTEM_ID = "barkito-ria-nova";

  private static final String SYSTEM_NAME = "Barkito";

  /** Where consumers of the feed write about it. */
  private static final String FEED_CONTACT_EMAIL = "barkito@ua.pt";

  /** The only language of the feed's texts. */
  private static final String LANGUAGE = "en";

  /**
   * GBFS requires the range of an electric vehicle; Barkito does not measure it, so this is an
   * estimate for a full battery of a canal boat at cruising speed.
   */
  private static final int MAX_RANGE_METERS = 20_000;

  /** GBFS has no form factor for boats. */
  private static final String FORM_FACTOR = "other";

  private static final String PROPULSION = "electric";

  private static final String CURRENCY = "EUR";

  /** Prices in the domain are in cents; GBFS writes them in the currency's unit. */
  private static final int CENTS_SCALE = 2;

  /** Every started minute of a trip is charged (BR11). */
  private static final int ONE_MINUTE = 1;

  private static final DateTimeFormatter OSM_TIME = DateTimeFormatter.ofPattern("HH:mm");

  private static final List<String> FILES =
      List.of(
          "gbfs",
          "system_information",
          "vehicle_types",
          "station_information",
          "station_status",
          "system_pricing_plans");

  private final GbfsFeedService feed;

  public GbfsController(GbfsFeedService feed) {
    this.feed = feed;
  }

  @Operation(summary = "GBFS discovery: the URL of every file of the feed")
  @GetMapping("/gbfs.json")
  public File<Discovery> discovery() {
    String base = ServletUriComponentsBuilder.fromCurrentContextPath().path(PATH).toUriString();
    return file(
        new Discovery(
            FILES.stream().map(name -> new Feed(name, base + "/" + name + ".json")).toList()));
  }

  @Operation(summary = "GBFS system information, with the operating hours (BR6)")
  @GetMapping("/system_information.json")
  public File<SystemInformation> systemInformation() {
    return file(
        new SystemInformation(
            SYSTEM_ID,
            List.of(LANGUAGE),
            localized(SYSTEM_NAME),
            openingHours(feed.operatingHours()),
            FEED_CONTACT_EMAIL,
            feed.zone().getId()));
  }

  @Operation(summary = "GBFS vehicle types: the boat types")
  @GetMapping("/vehicle_types.json")
  public File<VehicleTypes> vehicleTypes() {
    return file(
        new VehicleTypes(
            Arrays.stream(BoatType.values())
                .map(
                    type ->
                        new VehicleType(
                            id(type),
                            FORM_FACTOR,
                            PROPULSION,
                            MAX_RANGE_METERS,
                            type.capacity(),
                            localized(type.name() + " boat"),
                            id(type)))
                .toList()));
  }

  @Operation(summary = "GBFS station information: the docks")
  @GetMapping("/station_information.json")
  public File<StationInformation> stationInformation() {
    return file(
        new StationInformation(
            feed.stations().stream()
                .map(
                    station ->
                        new Station(
                            station.dock().id().toString(),
                            localized(station.dock().name()),
                            station.dock().position().latitude(),
                            station.dock().position().longitude(),
                            station.berthsInService()))
                .toList()));
  }

  @Operation(summary = "GBFS station status: bookable boats and free berths of each dock (BR14)")
  @GetMapping("/station_status.json")
  public File<StationStatus> stationStatus() {
    boolean renting = feed.isRenting();
    String now = timestamp(feed.now());
    return file(
        new StationStatus(
            feed.stations().stream().map(station -> state(station, renting, now)).toList()));
  }

  @Operation(
      summary = "GBFS pricing plans: unlock fee and price per minute of each boat type (BR11)")
  @GetMapping("/system_pricing_plans.json")
  public File<PricingPlans> pricingPlans() {
    return file(
        new PricingPlans(
            Arrays.stream(BoatType.values())
                .map(
                    type ->
                        new PricingPlan(
                            id(type),
                            localized(type.name() + " boat"),
                            CURRENCY,
                            euros(type.unlockFeeCents()),
                            false,
                            localized("Unlock fee plus every started minute of the trip"),
                            List.of(
                                new MinuteRate(0, euros(type.tripCentsPerMinute()), ONE_MINUTE))))
                .toList()));
  }

  private static StationState state(StationAvailability station, boolean renting, String now) {
    return new StationState(
        station.dock().id().toString(),
        station.totalAvailable(),
        Arrays.stream(BoatType.values())
            .map(type -> new VehicleTypeCount(id(type), station.availableBoats().get(type)))
            .toList(),
        station.freeBerths(),
        true,
        renting,
        station.freeBerths() > 0,
        now);
  }

  private <T> File<T> file(T data) {
    return new File<>(timestamp(feed.now()), TTL_SECONDS, VERSION, data);
  }

  private static String timestamp(Instant instant) {
    return instant.truncatedTo(ChronoUnit.SECONDS).toString();
  }

  private static String openingHours(OperatingHours hours) {
    return "Mo-Su %s-%s"
        .formatted(hours.opensAt().format(OSM_TIME), hours.closesAt().format(OSM_TIME));
  }

  private static String id(BoatType type) {
    return type.name().toLowerCase(Locale.ROOT);
  }

  private static List<LocalizedString> localized(String text) {
    return List.of(new LocalizedString(text, LANGUAGE));
  }

  private static BigDecimal euros(int cents) {
    return BigDecimal.valueOf(cents, CENTS_SCALE);
  }
}
