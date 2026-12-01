package pt.ua.tqs.barkito.fleet.models;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

class BoatTest {

  private static final int FULL_BATTERY = 100;

  private static Boat boatIn(BoatState state) {
    return Boat.restore(UUID.randomUUID(), "B-16", BoatType.XL, UUID.randomUUID(), state, null);
  }

  private static final UUID BERTH = UUID.randomUUID();

  private static BoatStatus reading(int batteryPercent, List<String> faults) {
    return new BoatStatus(batteryPercent, null, null, true, true, faults);
  }

  private static Boat inactiveBoatReporting(UUID berth, boolean pluggedIn, int batteryPercent) {
    BoatStatus status = new BoatStatus(batteryPercent, berth, null, true, pluggedIn, List.of());
    return Boat.restore(
        UUID.randomUUID(), "B-16", BoatType.XL, UUID.randomUUID(), BoatState.INACTIVE, status);
  }

  @Test
  void newlyRegisteredBoatStartsInactive() {
    UUID dock = UUID.randomUUID();

    Boat boat = Boat.register("B-16", BoatType.XL, dock);

    assertThat(boat.state()).isEqualTo(BoatState.INACTIVE);
    assertThat(boat.code()).isEqualTo("B-16");
    assertThat(boat.type()).isEqualTo(BoatType.XL);
    assertThat(boat.homeDockId()).isEqualTo(dock);
    assertThat(boat.id()).isNotNull();
  }

  @Test
  void aNewlyRegisteredBoatHasNoStatus() {
    assertThat(Boat.register("B-16", BoatType.XL, UUID.randomUUID()).status()).isEmpty();
  }

  @ParameterizedTest
  @CsvSource({"29, CHARGING", "30, AVAILABLE", "100, AVAILABLE"})
  void chargingBoatBecomesAvailableAtThirtyPercent(int batteryPercent, BoatState expected) {
    Boat boat = boatIn(BoatState.CHARGING);
    BoatStatus status = reading(batteryPercent, List.of());

    UUID id = boat.id();

    boat.applyStatus(status);

    assertThat(boat.state()).isEqualTo(expected);
    assertThat(boat.status()).contains(status);
    assertThat(boat.id()).isEqualTo(id);
  }

  @ParameterizedTest
  @EnumSource(
      value = BoatState.class,
      names = {"AVAILABLE", "CHARGING", "RESERVED"})
  void faultSendsAvailableChargingOrReservedBoatToRepair(BoatState state) {
    Boat boat = boatIn(state);

    boat.applyStatus(reading(50, List.of("MOTOR")));

    assertThat(boat.state()).isEqualTo(BoatState.REPAIR_REQUIRED);
  }

  @Test
  void faultTakesPriorityOverFullBattery() {
    Boat boat = boatIn(BoatState.CHARGING);

    boat.applyStatus(reading(FULL_BATTERY, List.of("MOTOR")));

    assertThat(boat.state()).isEqualTo(BoatState.REPAIR_REQUIRED);
  }

  @ParameterizedTest
  @EnumSource(
      value = BoatState.class,
      names = {"INACTIVE", "IN_USE", "REPAIR_REQUIRED"})
  void otherStatesKeepTheirStateButStoreTheStatus(BoatState state) {
    BoatStatus status = reading(FULL_BATTERY, List.of("MOTOR"));

    Boat boat = boatIn(state);

    boat.applyStatus(status);

    assertThat(boat.state()).isEqualTo(state);
    assertThat(boat.status()).contains(status);
  }

  @Test
  void aCleanReadingDoesNotLeaveRepair() {
    Boat boat = boatIn(BoatState.REPAIR_REQUIRED);

    boat.applyStatus(reading(FULL_BATTERY, List.of()));

    assertThat(boat.state()).isEqualTo(BoatState.REPAIR_REQUIRED);
  }

  @ParameterizedTest
  @CsvSource({"29, CHARGING", "30, AVAILABLE", "100, AVAILABLE"})
  void activatingAMooredPluggedInBoatChargesItUntilThirtyPercent(
      int batteryPercent, BoatState expected) {
    Boat boat = inactiveBoatReporting(BERTH, true, batteryPercent);

    Optional<BoatStatus> status = boat.status();

    boat.activate();

    assertThat(boat.state()).isEqualTo(expected);
    assertThat(boat.status()).isEqualTo(status);
  }

  @Test
  void aBoatNotPluggedInIsNotActivated() {
    Boat boat = inactiveBoatReporting(BERTH, false, FULL_BATTERY);

    assertThatThrownBy(boat::activate)
        .isInstanceOf(BoatTransitionRefusedException.class)
        .hasMessageContaining("moored in a berth and plugged in");
  }

  @Test
  void aBoatNotMooredInABerthIsNotActivated() {
    Boat boat = inactiveBoatReporting(null, true, FULL_BATTERY);

    assertThatThrownBy(boat::activate).isInstanceOf(BoatTransitionRefusedException.class);
  }

  @Test
  void aBoatWithoutTelemetryIsNotActivated() {
    Boat boat = Boat.register("B-16", BoatType.XL, UUID.randomUUID());

    assertThatThrownBy(boat::activate).isInstanceOf(BoatTransitionRefusedException.class);
  }

  @ParameterizedTest
  @EnumSource(value = BoatState.class, names = "INACTIVE", mode = EnumSource.Mode.EXCLUDE)
  void onlyAnInactiveBoatIsActivated(BoatState state) {
    Boat boat =
        Boat.restore(
            UUID.randomUUID(),
            "B-16",
            BoatType.XL,
            UUID.randomUUID(),
            state,
            new BoatStatus(FULL_BATTERY, BERTH, null, true, true, List.of()));

    assertThatThrownBy(boat::activate)
        .isInstanceOf(BoatTransitionRefusedException.class)
        .hasMessageContaining(state.name());
  }

  @ParameterizedTest
  @EnumSource(
      value = BoatState.class,
      names = {"AVAILABLE", "CHARGING"})
  void anAvailableOrChargingBoatIsDeactivated(BoatState state) {
    BoatStatus status = reading(FULL_BATTERY, List.of());
    Boat boat =
        Boat.restore(UUID.randomUUID(), "B-16", BoatType.XL, UUID.randomUUID(), state, status);

    UUID id = boat.id();

    boat.deactivate();

    assertThat(boat.state()).isEqualTo(BoatState.INACTIVE);
    assertThat(boat.status()).contains(status);
    assertThat(boat.id()).isEqualTo(id);
  }

  @ParameterizedTest
  @EnumSource(
      value = BoatState.class,
      names = {"AVAILABLE", "CHARGING"},
      mode = EnumSource.Mode.EXCLUDE)
  void onlyAnAvailableOrChargingBoatIsDeactivated(BoatState state) {
    Boat boat = boatIn(state);

    assertThatThrownBy(boat::deactivate)
        .isInstanceOf(BoatTransitionRefusedException.class)
        .hasMessageContaining(state.name());
  }

  @ParameterizedTest(name = "{0} with {1} % battery is bookable: {2}")
  @CsvSource({
    "AVAILABLE, 30, true",
    "AVAILABLE, 29, false",
    "AVAILABLE, 100, true",
    "CHARGING, 80, false",
    "RESERVED, 80, false",
    "IN_USE, 80, false"
  })
  void aBoatIsBookableOnlyWhenAvailableWithAtLeast30PercentBattery(
      BoatState state, int battery, boolean bookable) {
    Boat boat =
        Boat.restore(
            UUID.randomUUID(),
            "B-16",
            BoatType.XL,
            UUID.randomUUID(),
            state,
            reading(battery, List.of()));

    assertThat(boat.isBookable()).isEqualTo(bookable);
  }

  @Test
  void anAvailableBoatWithNoReadingYetIsNotBookable() {
    assertThat(boatIn(BoatState.AVAILABLE).isBookable()).isFalse();
  }

  @Test
  void aBookableBoatIsReserved() {
    Boat boat =
        Boat.restore(
            UUID.randomUUID(),
            "B-16",
            BoatType.XL,
            UUID.randomUUID(),
            BoatState.AVAILABLE,
            reading(30, List.of()));

    Optional<BoatStatus> status = boat.status();

    boat.reserve();

    assertThat(boat.state()).isEqualTo(BoatState.RESERVED);
    assertThat(boat.status()).isEqualTo(status);
  }

  @ParameterizedTest
  @CsvSource({"AVAILABLE, 29", "CHARGING, 80", "RESERVED, 80", "IN_USE, 80", "INACTIVE, 80"})
  void aBoatThatIsNotBookableIsNotReserved(BoatState state, int battery) {
    Boat boat =
        Boat.restore(
            UUID.randomUUID(),
            "B-16",
            BoatType.XL,
            UUID.randomUUID(),
            state,
            reading(battery, List.of()));

    assertThatThrownBy(boat::reserve)
        .isInstanceOf(BoatTransitionRefusedException.class)
        .hasMessageContaining("B-16");
  }

  @Test
  void releasingAReservedBoatMakesItAvailable() {
    Boat boat = boatIn(BoatState.RESERVED);

    boat.release();

    assertThat(boat.state()).isEqualTo(BoatState.AVAILABLE);
  }

  @ParameterizedTest
  @EnumSource(
      value = BoatState.class,
      names = {"RESERVED"},
      mode = EnumSource.Mode.EXCLUDE)
  void onlyAReservedBoatIsReleased(BoatState state) {
    Boat boat = boatIn(state);

    assertThatThrownBy(boat::release).isInstanceOf(BoatTransitionRefusedException.class);
  }

  private static Boat boatReporting(
      BoatState state, boolean pluggedIn, int batteryPercent, List<String> faults) {
    BoatStatus status = new BoatStatus(batteryPercent, BERTH, null, true, pluggedIn, faults);
    return Boat.restore(UUID.randomUUID(), "B-12", BoatType.XL, UUID.randomUUID(), state, status);
  }

  @ParameterizedTest
  @CsvSource({"10, CHARGING", "29, CHARGING", "30, AVAILABLE"})
  void aBoatPluggedInByATechnicianStartsCharging(int batteryPercent, BoatState expected) {
    Boat boat = boatReporting(BoatState.CHARGE_REQUIRED, true, batteryPercent, List.of());

    boat.pluggedInByTechnician();

    assertThat(boat.state()).isEqualTo(expected);
  }

  @Test
  void aBoatThatDoesNotReportBeingPluggedInIsNotChargedByATechnician() {
    Boat boat = boatReporting(BoatState.CHARGE_REQUIRED, false, 10, List.of());

    assertThatThrownBy(boat::pluggedInByTechnician)
        .isInstanceOf(BoatTransitionRefusedException.class)
        .hasMessageContaining("plugged in");
  }

  @ParameterizedTest
  @EnumSource(value = BoatState.class, names = "CHARGE_REQUIRED", mode = EnumSource.Mode.EXCLUDE)
  void onlyAChargeRequiredBoatIsPluggedInByATechnician(BoatState state) {
    Boat boat = boatReporting(state, true, 10, List.of());

    assertThatThrownBy(boat::pluggedInByTechnician)
        .isInstanceOf(BoatTransitionRefusedException.class)
        .hasMessageContaining(state.name());
  }

  @Test
  void aBoatWithoutTelemetryIsNotPluggedInByATechnician() {
    Boat boat = boatIn(BoatState.CHARGE_REQUIRED);

    assertThatThrownBy(boat::pluggedInByTechnician)
        .isInstanceOf(BoatTransitionRefusedException.class);
  }

  /** BR20 after a repair: plugged in charges; not plugged in, 30 % is the boundary. */
  @ParameterizedTest(name = "plugged in {0}, battery {1} % -> {2}")
  @CsvSource({
    "true, 29, CHARGING",
    "true, 30, AVAILABLE",
    "false, 29, CHARGE_REQUIRED",
    "false, 30, AVAILABLE"
  })
  void aRepairedBoatFollowsBr20(boolean pluggedIn, int batteryPercent, BoatState expected) {
    Boat boat = boatReporting(BoatState.REPAIR_REQUIRED, pluggedIn, batteryPercent, List.of());

    Optional<BoatStatus> status = boat.status();

    boat.repaired();

    assertThat(boat.state()).isEqualTo(expected);
    assertThat(boat.status()).isEqualTo(status);
  }

  @Test
  void aBoatThatStillReportsAFaultIsNotRepaired() {
    Boat boat = boatReporting(BoatState.REPAIR_REQUIRED, true, FULL_BATTERY, List.of("MOTOR"));

    assertThatThrownBy(boat::repaired)
        .isInstanceOf(BoatTransitionRefusedException.class)
        .hasMessageContaining("MOTOR");
  }

  @Test
  void aBoatWithoutTelemetryIsNotRepaired() {
    assertThatThrownBy(boatIn(BoatState.REPAIR_REQUIRED)::repaired)
        .isInstanceOf(BoatTransitionRefusedException.class)
        .hasMessageContaining("telemetry");
  }

  @ParameterizedTest
  @EnumSource(value = BoatState.class, names = "REPAIR_REQUIRED", mode = EnumSource.Mode.EXCLUDE)
  void onlyARepairRequiredBoatIsRepaired(BoatState state) {
    Boat boat = boatReporting(state, true, FULL_BATTERY, List.of());

    assertThatThrownBy(boat::repaired)
        .isInstanceOf(BoatTransitionRefusedException.class)
        .hasMessageContaining(state.name());
  }

  /** BR20 at the end of a trip: a fault or reported problem first, then the charger and battery. */
  @ParameterizedTest(name = "plugged in {0}, battery {1} %, fault {2}, problem {3} -> {4}")
  @CsvSource({
    "true, 29, false, false, CHARGING",
    "true, 30, false, false, AVAILABLE",
    "false, 29, false, false, CHARGE_REQUIRED",
    "false, 30, false, false, AVAILABLE",
    "true, 80, true, false, REPAIR_REQUIRED",
    "true, 80, false, true, REPAIR_REQUIRED"
  })
  void aBoatAtTheEndOfATripFollowsBr20(
      boolean pluggedIn,
      int batteryPercent,
      boolean fault,
      boolean problemReported,
      BoatState expected) {
    List<String> faults = fault ? List.of("MOTOR") : List.of();
    Boat boat = boatReporting(BoatState.IN_USE, pluggedIn, batteryPercent, faults);

    boat.endTrip(problemReported);

    assertThat(boat.state()).isEqualTo(expected);
  }

  @ParameterizedTest
  @EnumSource(value = BoatState.class, names = "IN_USE", mode = EnumSource.Mode.EXCLUDE)
  void onlyABoatInUseEndsATrip(BoatState state) {
    Boat boat = boatReporting(state, true, FULL_BATTERY, List.of());

    assertThatThrownBy(() -> boat.endTrip(false))
        .isInstanceOf(BoatTransitionRefusedException.class)
        .hasMessageContaining(state.name());
  }
}
