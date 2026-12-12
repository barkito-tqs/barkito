package pt.ua.tqs.barkito.gbfs.controller;

import java.math.BigDecimal;
import java.util.List;
import tools.jackson.databind.PropertyNamingStrategies.SnakeCaseStrategy;
import tools.jackson.databind.annotation.JsonNaming;

/**
 * The JSON of the GBFS v3.0 files (US-37), with the field names the GBFS specification spells. Only
 * the fields Barkito can fill are present.
 */
final class GbfsFiles {

  private GbfsFiles() {}

  /** The header every GBFS file shares around its data. */
  @JsonNaming(SnakeCaseStrategy.class)
  record File<T>(String lastUpdated, int ttl, String version, T data) {}

  /** A text in one language, as GBFS v3.0 writes every human-readable string. */
  record LocalizedString(String text, String language) {}

  /** gbfs.json: where the other files are. */
  record Discovery(List<Feed> feeds) {}

  record Feed(String name, String url) {}

  /** system_information.json. */
  @JsonNaming(SnakeCaseStrategy.class)
  record SystemInformation(
      String systemId,
      List<String> languages,
      List<LocalizedString> name,
      String openingHours,
      String feedContactEmail,
      String timezone) {}

  /** vehicle_types.json: one type per boat type. */
  @JsonNaming(SnakeCaseStrategy.class)
  record VehicleTypes(List<VehicleType> vehicleTypes) {}

  @JsonNaming(SnakeCaseStrategy.class)
  record VehicleType(
      String vehicleTypeId,
      String formFactor,
      String propulsionType,
      int maxRangeMeters,
      int riderCapacity,
      List<LocalizedString> name,
      String defaultPricingPlanId) {}

  /** station_information.json: the docks. */
  record StationInformation(List<Station> stations) {}

  @JsonNaming(SnakeCaseStrategy.class)
  record Station(
      String stationId, List<LocalizedString> name, double lat, double lon, long capacity) {}

  /** station_status.json: what each dock has now. */
  record StationStatus(List<StationState> stations) {}

  @JsonNaming(SnakeCaseStrategy.class)
  record StationState(
      String stationId,
      long numVehiclesAvailable,
      List<VehicleTypeCount> vehicleTypesAvailable,
      long numDocksAvailable,
      boolean isInstalled,
      boolean isRenting,
      boolean isReturning,
      String lastReported) {}

  @JsonNaming(SnakeCaseStrategy.class)
  record VehicleTypeCount(String vehicleTypeId, long count) {}

  /** system_pricing_plans.json: the price of a trip of each boat type. */
  record PricingPlans(List<PricingPlan> plans) {}

  @JsonNaming(SnakeCaseStrategy.class)
  record PricingPlan(
      String planId,
      List<LocalizedString> name,
      String currency,
      BigDecimal price,
      boolean isTaxable,
      List<LocalizedString> description,
      List<MinuteRate> perMinPricing) {}

  record MinuteRate(int start, BigDecimal rate, int interval) {}
}
