package pt.ua.tqs.barkito.fleet.models;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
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

  private static final UUID DOCK = UUID.randomUUID();

  private static final Berth BERTH_IN_SERVICE = new Berth(UUID.randomUUID(), DOCK, 1, true);

  private static BoatStatus reading(int batteryPercent, List<String> faults) {
    return new BoatStatus(batteryPercent, null, null, true, true, faults);
  }

  private static Boat inactiveBoatReporting(UUID dock, boolean pluggedIn, int batteryPercent) {
    BoatStatus status = new BoatStatus(batteryPercent, dock, null, true, pluggedIn, List.of());
    return Boat.restore(
        UUID.randomUUID(), "B-16", BoatType.XL, UUID.randomUUID(), BoatState.INACTIVE, status);
  }

  @Test
  @Requirement("BRK-42")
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
  @Requirement("BRK-42")
  void aNewlyRegisteredBoatHasNoStatus() {
    assertThat(Boat.register("B-16", BoatType.XL, UUID.randomUUID()).status()).isEmpty();
  }

  @ParameterizedTest
  @CsvSource({"29, CHARGING", "30, AVAILABLE", "100, AVAILABLE"})
  @Requirement("BRK-44")
  void activatingABoatPluggedInAtADockChargesItUntilThirtyPercent(
      int batteryPercent, BoatState expected) {
    Boat boat = inactiveBoatReporting(DOCK, true, batteryPercent);

    Optional<BoatStatus> status = boat.status();

    boat.activate(BERTH_IN_SERVICE);

    assertThat(boat.state()).isEqualTo(expected);
    assertThat(boat.status()).isEqualTo(status);
  }

  @Test
  @Requirement("BRK-44")
  void anActivatedBoatIsMooredInTheBerthTheOperatorChose() {
    Boat boat = inactiveBoatReporting(DOCK, true, FULL_BATTERY);

    boat.activate(BERTH_IN_SERVICE);

    assertThat(boat.berthId()).contains(BERTH_IN_SERVICE.id());
  }

  @Test
  @Requirement("BRK-44")
  void aBoatNotPluggedInIsNotActivated() {
    Boat boat = inactiveBoatReporting(DOCK, false, FULL_BATTERY);

    assertThatThrownBy(() -> boat.activate(BERTH_IN_SERVICE))
        .isInstanceOf(BoatTransitionRefusedException.class)
        .hasMessageContaining("at a dock and plugged in");
  }

  @Test
  @Requirement("BRK-44")
  void aBoatNotAtADockIsNotActivated() {
    Boat boat = inactiveBoatReporting(null, true, FULL_BATTERY);

    assertThatThrownBy(() -> boat.activate(BERTH_IN_SERVICE))
        .isInstanceOf(BoatTransitionRefusedException.class);
  }

  @Test
  @Requirement("BRK-44")
  void aBoatIsNotActivatedInABerthOfAnotherDock() {
    Boat boat = inactiveBoatReporting(DOCK, true, FULL_BATTERY);
    Berth elsewhere = new Berth(UUID.randomUUID(), UUID.randomUUID(), 1, true);

    assertThatThrownBy(() -> boat.activate(elsewhere))
        .isInstanceOf(BoatTransitionRefusedException.class)
        .hasMessageContaining("another dock");
    assertThat(boat.state()).isEqualTo(BoatState.INACTIVE);
    assertThat(boat.berthId()).isEmpty();
  }

  @Test
  @Requirement("BRK-44")
  void aBoatIsNotActivatedInABerthOutOfService() {
    Boat boat = inactiveBoatReporting(DOCK, true, FULL_BATTERY);
    Berth outOfService = new Berth(UUID.randomUUID(), DOCK, 2, false);

    assertThatThrownBy(() -> boat.activate(outOfService))
        .isInstanceOf(BoatTransitionRefusedException.class)
        .hasMessageContaining("out of service");
  }

  @Test
  @Requirement("BRK-44")
  void aBoatWithoutTelemetryIsNotActivated() {
    Boat boat = Boat.register("B-16", BoatType.XL, UUID.randomUUID());

    assertThatThrownBy(() -> boat.activate(BERTH_IN_SERVICE))
        .isInstanceOf(BoatTransitionRefusedException.class);
  }

  @ParameterizedTest
  @EnumSource(value = BoatState.class, names = "INACTIVE", mode = EnumSource.Mode.EXCLUDE)
  @Requirement("BRK-44")
  void onlyAnInactiveBoatIsActivated(BoatState state) {
    Boat boat =
        Boat.restore(
            UUID.randomUUID(),
            "B-16",
            BoatType.XL,
            UUID.randomUUID(),
            state,
            new BoatStatus(FULL_BATTERY, DOCK, null, true, true, List.of()));

    assertThatThrownBy(() -> boat.activate(BERTH_IN_SERVICE))
        .isInstanceOf(BoatTransitionRefusedException.class)
        .hasMessageContaining(state.name());
  }

  @ParameterizedTest
  @EnumSource(
      value = BoatState.class,
      names = {"AVAILABLE", "CHARGING"})
  @Requirement("BRK-44")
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
  @Requirement("BRK-44")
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
  @Requirement("BRK-50")
  void anAvailableBoatWithNoReadingYetIsNotBookable() {
    assertThat(boatIn(BoatState.AVAILABLE).isBookable()).isFalse();
  }

  @Test
  @Requirement("BRK-50")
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
  @Requirement("BRK-50")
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
  @Requirement("BRK-51")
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
  @Requirement("BRK-51")
  void onlyAReservedBoatIsReleased(BoatState state) {
    Boat boat = boatIn(state);

    assertThatThrownBy(boat::release).isInstanceOf(BoatTransitionRefusedException.class);
  }

  private static Boat boatReporting(
      BoatState state, boolean pluggedIn, int batteryPercent, List<String> faults) {
    BoatStatus status = new BoatStatus(batteryPercent, DOCK, null, true, pluggedIn, faults);
    return Boat.restore(UUID.randomUUID(), "B-12", BoatType.XL, UUID.randomUUID(), state, status);
  }

  @ParameterizedTest
  @CsvSource({"10, CHARGING", "29, CHARGING", "30, AVAILABLE"})
  @Requirement("BRK-59")
  void aBoatPluggedInByATechnicianStartsCharging(int batteryPercent, BoatState expected) {
    Boat boat = boatReporting(BoatState.CHARGE_REQUIRED, true, batteryPercent, List.of());

    boat.pluggedInByTechnician();

    assertThat(boat.state()).isEqualTo(expected);
  }

  @Test
  @Requirement("BRK-59")
  void aBoatThatDoesNotReportBeingPluggedInIsNotChargedByATechnician() {
    Boat boat = boatReporting(BoatState.CHARGE_REQUIRED, false, 10, List.of());

    assertThatThrownBy(boat::pluggedInByTechnician)
        .isInstanceOf(BoatTransitionRefusedException.class)
        .hasMessageContaining("plugged in");
  }

  @ParameterizedTest
  @EnumSource(value = BoatState.class, names = "CHARGE_REQUIRED", mode = EnumSource.Mode.EXCLUDE)
  @Requirement("BRK-59")
  void onlyAChargeRequiredBoatIsPluggedInByATechnician(BoatState state) {
    Boat boat = boatReporting(state, true, 10, List.of());

    assertThatThrownBy(boat::pluggedInByTechnician)
        .isInstanceOf(BoatTransitionRefusedException.class)
        .hasMessageContaining(state.name());
  }

  @Test
  @Requirement("BRK-59")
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
  @Requirement("BRK-59")
  void aBoatThatStillReportsAFaultIsNotRepaired() {
    Boat boat = boatReporting(BoatState.REPAIR_REQUIRED, true, FULL_BATTERY, List.of("MOTOR"));

    assertThatThrownBy(boat::repaired)
        .isInstanceOf(BoatTransitionRefusedException.class)
        .hasMessageContaining("MOTOR");
  }

  @Test
  @Requirement("BRK-59")
  void aBoatWithoutTelemetryIsNotRepaired() {
    assertThatThrownBy(boatIn(BoatState.REPAIR_REQUIRED)::repaired)
        .isInstanceOf(BoatTransitionRefusedException.class)
        .hasMessageContaining("telemetry");
  }

  @ParameterizedTest
  @EnumSource(value = BoatState.class, names = "REPAIR_REQUIRED", mode = EnumSource.Mode.EXCLUDE)
  @Requirement("BRK-59")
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

    boat.endTrip(BERTH_IN_SERVICE.id(), problemReported);

    assertThat(boat.state()).isEqualTo(expected);
  }

  @Test
  @Requirement("BRK-53")
  void aTripEndsWithTheBoatMooredInTheBerthTheUserChose() {
    Boat boat = boatReporting(BoatState.IN_USE, true, FULL_BATTERY, List.of());

    boat.endTrip(BERTH_IN_SERVICE.id(), false);

    assertThat(boat.berthId()).contains(BERTH_IN_SERVICE.id());
  }

  @Test
  @Requirement("BRK-52")
  void aRegisteredBoatHasASixDigitUnlockCode() {
    Boat boat = Boat.register("B-16", BoatType.XL, UUID.randomUUID());

    assertThat(UnlockCode.isValid(boat.unlockCode())).isTrue();
  }

  @Test
  @Requirement("BRK-52")
  void aRestoredBoatKeepsItsUnlockCode() {
    Boat boat =
        Boat.restore(
            UUID.randomUUID(),
            "B-16",
            BoatType.XL,
            UUID.randomUUID(),
            BoatState.AVAILABLE,
            null,
            "722692");

    assertThat(boat.unlockCode()).isEqualTo("722692");
  }

  @Test
  @Requirement("BRK-42")
  void eachTypeCarriesItsCapacity() {
    assertThat(BoatType.STANDARD.capacity()).isEqualTo(5);
    assertThat(BoatType.XL.capacity()).isEqualTo(10);
  }

  @Test
  @Requirement("BRK-52")
  void unlockingAnAvailableBoatPutsItInUse() {
    Boat boat =
        boatReporting(BoatState.AVAILABLE, false, Boat.MIN_BOOKABLE_BATTERY_PERCENT, List.of());

    boat.unlock();

    assertThat(boat.state()).isEqualTo(BoatState.IN_USE);
  }

  @Test
  @Requirement("BRK-52")
  void unlockingAReservedBoatPutsItInUse() {
    Boat boat = boatReporting(BoatState.RESERVED, false, FULL_BATTERY, List.of());

    boat.unlock();

    assertThat(boat.state()).isEqualTo(BoatState.IN_USE);
  }

  /** A boat that ended its last trip in {@link #BERTH_IN_SERVICE}, AVAILABLE again. */
  private static Boat mooredAvailableBoat() {
    Boat boat = boatReporting(BoatState.IN_USE, false, FULL_BATTERY, List.of());
    boat.endTrip(BERTH_IN_SERVICE.id(), false);
    return boat;
  }

  @Test
  @Requirement("BRK-52")
  void unlockingABoatFreesTheBerthItLeaves() {
    Boat boat = mooredAvailableBoat();

    boat.unlock();

    assertThat(boat.berthId()).isEmpty();
  }

  @Test
  @Requirement("BRK-52")
  void aBoatThatIsNotUnlockedKeepsItsBerth() {
    Boat boat = mooredAvailableBoat();
    boat.deactivate();

    assertThatThrownBy(boat::unlock).isInstanceOf(BoatTransitionRefusedException.class);
    assertThat(boat.berthId()).contains(BERTH_IN_SERVICE.id());
  }

  @Test
  @Requirement("BRK-52")
  void anAvailableBoatBelowTheMinimumBatteryIsNotUnlocked() {
    Boat boat =
        boatReporting(BoatState.AVAILABLE, false, Boat.MIN_BOOKABLE_BATTERY_PERCENT - 1, List.of());

    assertThatThrownBy(boat::unlock).isInstanceOf(BoatTransitionRefusedException.class);
    assertThat(boat.state()).isEqualTo(BoatState.AVAILABLE);
  }

  @ParameterizedTest
  @EnumSource(
      value = BoatState.class,
      names = {"AVAILABLE", "RESERVED"},
      mode = EnumSource.Mode.EXCLUDE)
  @Requirement("BRK-52")
  void onlyAnAvailableOrReservedBoatIsUnlocked(BoatState state) {
    Boat boat = boatReporting(state, false, FULL_BATTERY, List.of());

    assertThatThrownBy(boat::unlock)
        .isInstanceOf(BoatTransitionRefusedException.class)
        .hasMessageContaining(state.name());
    assertThat(boat.state()).isEqualTo(state);
  }

  @ParameterizedTest
  @EnumSource(value = BoatState.class, names = "IN_USE", mode = EnumSource.Mode.EXCLUDE)
  @Requirement("BRK-53")
  void onlyABoatInUseEndsATrip(BoatState state) {
    Boat boat = boatReporting(state, true, FULL_BATTERY, List.of());

    assertThatThrownBy(() -> boat.endTrip(BERTH_IN_SERVICE.id(), false))
        .isInstanceOf(BoatTransitionRefusedException.class)
        .hasMessageContaining(state.name());
  }

  @Test
  @Requirement("BRK-48")
  void aRetiredBoatLeavesItsBerthWithItsReason() {
    Boat boat = inactiveBoatReporting(DOCK, true, FULL_BATTERY);
    boat.activate(BERTH_IN_SERVICE);
    boat.deactivate();

    boat.retire(RetirementReason.LOST);

    assertThat(boat.state()).isEqualTo(BoatState.RETIRED);
    assertThat(boat.retirementReason()).contains(RetirementReason.LOST);
    assertThat(boat.berthId()).isEmpty();
  }

  /** Transitions 25 to 28: only these states, each for the reasons that fit it. */
  @Test
  @Requirement("BRK-48")
  void aBoatIsNotRetiredFromAnotherStateOrForAReasonThatDoesNotFitItsState() {
    Boat available = boatIn(BoatState.AVAILABLE);
    Boat toTow = boatIn(BoatState.TOW_REQUIRED);

    assertThatThrownBy(() -> available.retire(RetirementReason.LOST))
        .isInstanceOf(BoatTransitionRefusedException.class);
    assertThatThrownBy(() -> toTow.retire(RetirementReason.IRREPARABLE))
        .isInstanceOf(BoatTransitionRefusedException.class);
    assertThat(available.state()).isEqualTo(BoatState.AVAILABLE);
    assertThat(toTow.state()).isEqualTo(BoatState.TOW_REQUIRED);
  }

  /** Transition 29: RETIRED is final. */
  @Test
  @Requirement("BRK-48")
  void noReadingOrActionMovesARetiredBoat() {
    Boat boat = boatIn(BoatState.REPAIR_REQUIRED);
    boat.retire(RetirementReason.IRREPARABLE);

    boat.applyStatus(reading(FULL_BATTERY, List.of("MOTOR_OVERHEAT")));

    assertThat(boat.state()).isEqualTo(BoatState.RETIRED);
    assertThatThrownBy(() -> boat.retire(RetirementReason.LOST))
        .isInstanceOf(BoatTransitionRefusedException.class);
    assertThatThrownBy(() -> boat.activate(BERTH_IN_SERVICE))
        .isInstanceOf(BoatTransitionRefusedException.class);
  }

  /** Transition 21 (BR16): 0 % battery or any fault outside a dock ends an IN_USE boat's trip. */
  @ParameterizedTest
  @CsvSource({
    // battery, fault, atDock, withPosition, expected
    "0,  false, false, true,  TOW_REQUIRED",
    "1,  true,  false, true,  TOW_REQUIRED",
    "0,  false, false, false, TOW_REQUIRED",
    "1,  false, false, true,  IN_USE",
    "0,  false, true,  false, IN_USE",
    "50, true,  true,  false, IN_USE"
  })
  @Requirement("BRK-64")
  void aBoatInUseFollowsBr16(
      int battery, boolean fault, boolean atDock, boolean withPosition, BoatState expected) {
    Boat boat = boatIn(BoatState.IN_USE);
    BoatStatus status =
        new BoatStatus(
            battery,
            atDock ? DOCK : null,
            withPosition ? new Position(40.64, -8.65) : null,
            false,
            false,
            fault ? List.of("MOTOR_OVERHEAT") : List.of());

    boat.applyStatus(status);

    assertThat(boat.state()).isEqualTo(expected);
    assertThat(boat.berthId()).isEmpty();
  }

  /** Transition 22 (BR16): a RETURN_REQUIRED boat whose battery runs out needs a tow. */
  @ParameterizedTest
  @CsvSource({"0, false, TOW_REQUIRED", "1, false, RETURN_REQUIRED", "5, true, RETURN_REQUIRED"})
  @Requirement("BRK-64")
  void aReturnRequiredBoatWhoseBatteryRunsOutNeedsATow(
      int battery, boolean fault, BoatState expected) {
    Boat boat = boatIn(BoatState.RETURN_REQUIRED);
    BoatStatus status =
        new BoatStatus(
            battery, null, null, false, false, fault ? List.of("MOTOR_OVERHEAT") : List.of());

    boat.applyStatus(status);

    assertThat(boat.state()).isEqualTo(expected);
  }

  /** A TOW_REQUIRED boat stays TOW_REQUIRED whatever the reading reports. */
  @Test
  @Requirement("BRK-64")
  void aTowRequiredBoatStaysTowRequired() {
    Boat boat = boatIn(BoatState.TOW_REQUIRED);

    boat.applyStatus(new BoatStatus(0, null, null, false, false, List.of("MOTOR_OVERHEAT")));

    assertThat(boat.state()).isEqualTo(BoatState.TOW_REQUIRED);
  }

  /** Transitions 23 and 24 (US-25): a boat towed or brought back to a dock follows BR20. */
  @ParameterizedTest
  @CsvSource({
    "TOW_REQUIRED, true, 50, MOTOR_OVERHEAT, REPAIR_REQUIRED",
    "TOW_REQUIRED, true, 10, , CHARGING",
    "RETURN_REQUIRED, true, 50, , AVAILABLE",
    "RETURN_REQUIRED, false, 29, , CHARGE_REQUIRED",
    "RETURN_REQUIRED, false, 30, , AVAILABLE"
  })
  @Requirement("BRK-67")
  void aBoatTowedOrBroughtBackIsMooredFollowingTheFaultsTheChargerAndTheBattery(
      BoatState state, boolean pluggedIn, int batteryPercent, String fault, BoatState expected) {
    Boat boat =
        boatReporting(state, pluggedIn, batteryPercent, fault == null ? List.of() : List.of(fault));

    boat.moored(BERTH_IN_SERVICE);

    assertThat(boat.state()).isEqualTo(expected);
    assertThat(boat.berthId()).contains(BERTH_IN_SERVICE.id());
  }

  @Test
  @Requirement("BRK-67")
  void aBoatIsNotMooredInABerthOfAnotherDockOrOutOfService() {
    Boat boat = boatReporting(BoatState.TOW_REQUIRED, true, 50, List.of());
    Berth elsewhere = new Berth(UUID.randomUUID(), UUID.randomUUID(), 1, true);
    Berth outOfService = new Berth(UUID.randomUUID(), DOCK, 2, false);

    assertThatThrownBy(() -> boat.moored(elsewhere))
        .isInstanceOf(BoatTransitionRefusedException.class);
    assertThatThrownBy(() -> boat.moored(outOfService))
        .isInstanceOf(BoatTransitionRefusedException.class);
    assertThat(boat.state()).isEqualTo(BoatState.TOW_REQUIRED);
    assertThat(boat.berthId()).isEmpty();
  }

  @ParameterizedTest
  @EnumSource(
      value = BoatState.class,
      names = {"TOW_REQUIRED", "RETURN_REQUIRED"},
      mode = EnumSource.Mode.EXCLUDE)
  @Requirement("BRK-67")
  void onlyABoatWaitingForATowOrARecoveryIsMooredByATechnician(BoatState state) {
    Boat boat = boatReporting(state, true, 50, List.of());

    assertThatThrownBy(() -> boat.moored(BERTH_IN_SERVICE))
        .isInstanceOf(BoatTransitionRefusedException.class)
        .hasMessageContaining(state.name());
  }

  /** Lifecycle transition 20 (BR15): an IN_USE boat abandoned outside a dock needs a recovery. */
  @Test
  @Requirement("BRK-63")
  void abandonMovesInUseToReturnRequired() {
    Boat boat = boatReporting(BoatState.IN_USE, false, FULL_BATTERY, List.of());

    boat.abandon();

    assertThat(boat.state()).isEqualTo(BoatState.RETURN_REQUIRED);
    assertThat(boat.berthId()).isEmpty();
  }

  /** Lifecycle transition 20 (BR15): only an IN_USE boat is abandoned. */
  @ParameterizedTest
  @EnumSource(value = BoatState.class, names = "IN_USE", mode = EnumSource.Mode.EXCLUDE)
  @Requirement("BRK-63")
  void abandonRefusedUnlessInUse(BoatState state) {
    Boat boat = boatReporting(state, false, FULL_BATTERY, List.of());

    assertThatThrownBy(boat::abandon)
        .isInstanceOf(BoatTransitionRefusedException.class)
        .hasMessageContaining(state.name());
  }
}
