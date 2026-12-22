package pt.ua.tqs.barkito.bdd;

import java.util.UUID;

/**
 * Telemetry messages in the format of the fleet telemetry contract, as the simulator publishes
 * them. The contract has no charger field: a boat locked at a dock is plugged in.
 */
final class ContractTelemetry {

  private ContractTelemetry() {}

  /** A boat at the dock: locked (so plugged in) or unlocked, with an optional fault code. */
  static String atDock(String boat, int battery, boolean locked, UUID dock, String faultCode) {
    return message(
        boat,
        """
        {"batteryPercent":%d,"lockState":"%s","position":null,"hubId":"%s","faultCode":%s}"""
            .formatted(battery, locked ? "locked" : "unlocked", dock, quoted(faultCode)));
  }

  /** A boat on the canal, unlocked, away from every dock, with no fault. */
  static String onTheCanal(String boat, int battery) {
    return onTheCanal(boat, battery, null);
  }

  /** A boat on the canal, unlocked, away from every dock, with an optional fault code. */
  static String onTheCanal(String boat, int battery, String faultCode) {
    return message(
        boat,
        """
        {"batteryPercent":%d,"lockState":"unlocked","position":{"lat":40.64,"lon":-8.65},
        "hubId":null,"faultCode":%s}"""
            .formatted(battery, quoted(faultCode)));
  }

  private static String message(String boat, String data) {
    return """
        {"schemaVersion":"1.0.0","messageId":"%s","type":"telemetry",
        "timestamp":"2026-11-10T10:00:00Z","fleetId":"barkito","vehicleId":"%s","data":%s}"""
        .formatted(UUID.randomUUID(), boat, data);
  }

  private static String quoted(String value) {
    return value == null ? "null" : "\"%s\"".formatted(value);
  }
}
