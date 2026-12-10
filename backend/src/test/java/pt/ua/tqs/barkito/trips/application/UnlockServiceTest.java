package pt.ua.tqs.barkito.trips.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pt.ua.tqs.barkito.accounts.application.CustomerService;
import pt.ua.tqs.barkito.accounts.models.ReserveOrUnlockRefusedException;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.application.DockService;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.payments.application.DepositService;
import pt.ua.tqs.barkito.payments.models.DepositDeclinedException;
import pt.ua.tqs.barkito.rules.application.RulesService;
import pt.ua.tqs.barkito.rules.models.RulesOfUse;
import pt.ua.tqs.barkito.trips.models.CustomerProfile;
import pt.ua.tqs.barkito.trips.models.Reservation;
import pt.ua.tqs.barkito.trips.models.ReservationExpiredException;
import pt.ua.tqs.barkito.trips.models.ReservationStatus;
import pt.ua.tqs.barkito.trips.models.Trip;
import pt.ua.tqs.barkito.trips.models.TripStatus;
import pt.ua.tqs.barkito.trips.port.BoatCommandRejectedException;
import pt.ua.tqs.barkito.trips.port.BoatCommandTimeoutException;
import pt.ua.tqs.barkito.trips.port.BoatControl;
import pt.ua.tqs.barkito.trips.port.CustomerProfiles;
import pt.ua.tqs.barkito.trips.repository.ReservationRepository;
import pt.ua.tqs.barkito.trips.repository.TripRepository;

/** US-12: an end user unlocks a boat, reserved or not, with the code below its QR code. */
@ExtendWith(MockitoExtension.class)
@Requirement("BRK-52")
class UnlockServiceTest {

  private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
  private static final LocalDate TODAY = LocalDate.of(2026, 12, 7);
  private static final String CUSTOMER = "dev-end_user";
  private static final String OTHER_CUSTOMER = "someone-else";
  private static final String CODE = "722692";
  private static final String BOAT_CODE = "BK-01";
  private static final int BATTERY_PERCENT = 80;

  @Mock private BoatService boats;
  @Mock private DockService docks;
  @Mock private ReservationRepository reservations;
  @Mock private ReservationService reservationService;
  @Mock private TripRepository trips;
  @Mock private CustomerService customers;
  @Mock private CustomerProfiles profiles;
  @Mock private DepositService deposits;
  @Mock private BoatControl boatControl;
  @Mock private UnlockAttempts attempts;
  @Mock private RulesService rulesOfUse;

  @BeforeEach
  void anEligibleAdultAndNoActiveBoat() {
    lenient().when(rulesOfUse.current()).thenReturn(RulesOfUse.DEFAULT);
    lenient()
        .when(profiles.profileOf(CUSTOMER))
        .thenReturn(new CustomerProfile(LocalDate.of(1990, 1, 1)));
    lenient().when(trips.saveAndFlush(any(Trip.class))).thenAnswer(call -> call.getArgument(0));
    lenient()
        .when(reservations.saveAndFlush(any(Reservation.class)))
        .thenAnswer(call -> call.getArgument(0));
    lenient()
        .when(reservations.findByCustomerIdAndStatus(anyString(), eq(ReservationStatus.ACTIVE)))
        .thenReturn(Optional.empty());
    lenient()
        .when(trips.findByCustomerIdAndStatus(anyString(), eq(TripStatus.IN_PROGRESS)))
        .thenReturn(Optional.empty());
  }

  private UnlockService serviceAt(String time) {
    ZonedDateTime now = TODAY.atTime(LocalTime.parse(time)).atZone(LISBON);
    return new UnlockService(
        boats,
        docks,
        reservations,
        reservationService,
        trips,
        customers,
        profiles,
        deposits,
        boatControl,
        rulesOfUse,
        attempts,
        Clock.fixed(now.toInstant(), LISBON));
  }

  private static Boat boat(BoatType type, BoatState state, int batteryPercent) {
    BoatStatus status = new BoatStatus(batteryPercent, null, null, true, false, List.of());
    return Boat.restore(UUID.randomUUID(), BOAT_CODE, type, UUID.randomUUID(), state, status, CODE);
  }

  private Boat boatBehindTheCode(BoatType type, BoatState state, int batteryPercent) {
    Boat boat = boat(type, state, batteryPercent);
    when(boats.findByUnlockCode(CODE)).thenReturn(Optional.of(boat));
    lenient()
        .when(boats.unlock(boat.id()))
        .thenAnswer(
            call ->
                Boat.restore(
                    boat.id(),
                    BOAT_CODE,
                    type,
                    boat.homeDockId(),
                    BoatState.IN_USE,
                    boat.status().orElseThrow(),
                    CODE));
    return boat;
  }

  /** An AVAILABLE boat moored in {@code berth}, where its last trip ended. */
  private Boat mooredAvailableBoat(UUID berth) {
    Boat boat = boat(BoatType.STANDARD, BoatState.IN_USE, BATTERY_PERCENT);
    boat.endTrip(berth, false);
    when(boats.findByUnlockCode(CODE)).thenReturn(Optional.of(boat));
    when(boats.unlock(boat.id()))
        .thenAnswer(
            call -> {
              boat.unlock();
              return boat;
            });
    return boat;
  }

  @Test
  @Requirement("BRK-71")
  void aTripStartsFromTheDockOfTheBoatsBerth() {
    UUID berth = UUID.randomUUID();
    UUID dock = UUID.randomUUID();
    mooredAvailableBoat(berth);
    when(docks.dockOfBerth(berth)).thenReturn(Optional.of(dock));

    TripDetails details = serviceAt("10:00").unlock(CUSTOMER, CODE, 1);

    assertThat(details.trip().startDockId()).contains(dock);
  }

  @Test
  @Requirement("BRK-71")
  void aBoatWithoutABerthStartsATripWithNoStartDock() {
    availableBoat();

    TripDetails details = serviceAt("10:00").unlock(CUSTOMER, CODE, 1);

    assertThat(details.trip().startDockId()).isEmpty();
    verifyNoInteractions(docks);
  }

  private Boat availableBoat() {
    return boatBehindTheCode(BoatType.STANDARD, BoatState.AVAILABLE, BATTERY_PERCENT);
  }

  private Reservation reservationOf(String customer, Boat boat, String startedAt) {
    Reservation reservation =
        Reservation.start(
            customer,
            boat.id(),
            boat.type(),
            TODAY.atTime(LocalTime.parse(startedAt)).atZone(LISBON).toInstant());
    when(reservations.findByBoatIdAndStatus(boat.id(), ReservationStatus.ACTIVE))
        .thenReturn(List.of(reservation));
    return reservation;
  }

  private void assertRefusedBy(UnlockService service, int passengers, String rule) {
    assertThatThrownBy(() -> service.unlock(CUSTOMER, CODE, passengers))
        .isInstanceOfSatisfying(
            UnlockRefusedException.class, e -> assertThat(e.rule()).isEqualTo(rule));
    verifyNoInteractions(boatControl, deposits);
  }

  @Test
  void anUnknownCodeIsRefusedAndNoCommandIsSent() {
    when(boats.findByUnlockCode(CODE)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> serviceAt("10:00").unlock(CUSTOMER, CODE, 1))
        .isInstanceOf(UnknownUnlockCodeException.class)
        .hasMessage("This code is not valid.");
    verifyNoInteractions(boatControl, deposits);
    verify(attempts).recordInvalidCode(CUSTOMER);
  }

  @Test
  void aUserWithTooManyInvalidCodesIsRefusedBeforeTheCodeIsLookedUp() {
    doThrow(new TooManyUnlockAttemptsException()).when(attempts).requireCanTry(CUSTOMER);

    assertThatThrownBy(() -> serviceAt("10:00").unlock(CUSTOMER, CODE, 1))
        .isInstanceOf(TooManyUnlockAttemptsException.class);
    verifyNoInteractions(boats, boatControl, deposits);
  }

  @Test
  void aValidCodeIsNotCountedAsAnInvalidAttempt() {
    availableBoat();

    serviceAt("10:00").unlock(CUSTOMER, CODE, 1);

    verify(attempts, never()).recordInvalidCode(any());
  }

  @Test
  @Requirement("BRK-55")
  void anAvailableBoatIsUnlockedAfterItsDepositIsHeld() {
    Boat boat = availableBoat();

    TripDetails details = serviceAt("10:00").unlock(CUSTOMER, CODE, 3);

    assertThat(details.boat().state()).isEqualTo(BoatState.IN_USE);
    assertThat(details.trip().passengers()).isEqualTo(3);
    assertThat(details.trip().customerId()).isEqualTo(CUSTOMER);
    assertThat(details.trip().reservationId()).isEmpty();
    InOrder order = inOrder(customers, boats, trips, deposits, boatControl);
    order.verify(customers).lockAccount(CUSTOMER);
    order.verify(boats).unlock(boat.id());
    order.verify(trips).saveAndFlush(details.trip());
    order.verify(deposits).hold(CUSTOMER, details.trip().id(), BoatType.STANDARD);
    order.verify(boatControl).unlock(BOAT_CODE);
  }

  @Test
  void aBoatReservedByAnotherUserIsRefusedAndStaysReserved() {
    Boat boat = boatBehindTheCode(BoatType.STANDARD, BoatState.RESERVED, BATTERY_PERCENT);
    reservationOf(OTHER_CUSTOMER, boat, "09:55");

    assertThatThrownBy(() -> serviceAt("10:00").unlock(CUSTOMER, CODE, 1))
        .isInstanceOf(BoatReservedException.class)
        .hasMessage("This boat is reserved by someone else.");
    verify(boats, never()).unlock(any());
    verifyNoInteractions(boatControl, deposits);
  }

  @Test
  void theUserWhoReservedTheBoatUnlocksItAndTheReservationBecomesTheTrip() {
    Boat boat = boatBehindTheCode(BoatType.STANDARD, BoatState.RESERVED, BATTERY_PERCENT);
    Reservation reservation = reservationOf(CUSTOMER, boat, "09:45:01");

    TripDetails details = serviceAt("09:59:59").unlock(CUSTOMER, CODE, 2);

    assertThat(reservation.status()).isEqualTo(ReservationStatus.CONVERTED);
    assertThat(details.trip().reservationId()).contains(reservation.id());
    verify(boatControl).unlock(BOAT_CODE);
  }

  @Test
  void aReservationAtFifteenMinutesExpiresAndTheUnlockIsRefused() {
    Boat boat = boatBehindTheCode(BoatType.STANDARD, BoatState.RESERVED, BATTERY_PERCENT);
    Reservation reservation = reservationOf(CUSTOMER, boat, "09:45");

    assertThatThrownBy(() -> serviceAt("10:00").unlock(CUSTOMER, CODE, 1))
        .isInstanceOf(ReservationExpiredException.class);
    verify(reservationService).expire(reservation.id());
    verify(boats, never()).unlock(any());
    verifyNoInteractions(boatControl, deposits);
  }

  @Test
  void aBoatThatIsNotBookableIsRefused() {
    boatBehindTheCode(BoatType.STANDARD, BoatState.CHARGING, BATTERY_PERCENT);

    assertThatThrownBy(() -> serviceAt("10:00").unlock(CUSTOMER, CODE, 1))
        .isInstanceOf(BoatNotBookableException.class)
        .hasMessage("This code cannot be used right now.");
    verifyNoInteractions(boatControl, deposits);
  }

  @ParameterizedTest
  @CsvSource({"29, false", "30, true"})
  void anAvailableBoatNeedsThirtyPercentBattery(int batteryPercent, boolean unlocked) {
    boatBehindTheCode(BoatType.STANDARD, BoatState.AVAILABLE, batteryPercent);

    if (unlocked) {
      serviceAt("10:00").unlock(CUSTOMER, CODE, 1);
      verify(boatControl).unlock(BOAT_CODE);
    } else {
      assertThatThrownBy(() -> serviceAt("10:00").unlock(CUSTOMER, CODE, 1))
          .isInstanceOf(BoatNotBookableException.class);
      verifyNoInteractions(boatControl);
    }
  }

  @Test
  void aUserOnATripCannotUnlockAnotherBoat() {
    availableBoat();
    when(trips.findByCustomerIdAndStatus(CUSTOMER, TripStatus.IN_PROGRESS))
        .thenReturn(
            Optional.of(
                Trip.start(
                    CUSTOMER,
                    UUID.randomUUID(),
                    BoatType.STANDARD,
                    TODAY.atTime(9, 30).atZone(LISBON).toInstant(),
                    RulesOfUse.DEFAULT.maxTripMinutes(),
                    1)));

    assertThatThrownBy(() -> serviceAt("10:00").unlock(CUSTOMER, CODE, 1))
        .isInstanceOf(ActiveBoatExistsException.class);
    verifyNoInteractions(boatControl, deposits);
  }

  /** BR3: a user on a trip hears about that trip first, whatever the boat behind the code. */
  @ParameterizedTest
  @CsvSource({
    "AVAILABLE, 80",
    "AVAILABLE, 29",
    "CHARGING, 80",
    "REPAIR_REQUIRED, 80",
    "RESERVED, 80"
  })
  void aUserOnATripIsToldSoWhateverTheBoatBehindTheCode(BoatState state, int batteryPercent) {
    Boat boat = boatBehindTheCode(BoatType.STANDARD, state, batteryPercent);
    lenient()
        .when(reservations.findByBoatIdAndStatus(boat.id(), ReservationStatus.ACTIVE))
        .thenReturn(
            List.of(
                Reservation.start(
                    OTHER_CUSTOMER,
                    boat.id(),
                    BoatType.STANDARD,
                    TODAY.atTime(9, 55).atZone(LISBON).toInstant())));
    when(trips.findByCustomerIdAndStatus(CUSTOMER, TripStatus.IN_PROGRESS))
        .thenReturn(
            Optional.of(
                Trip.start(
                    CUSTOMER,
                    UUID.randomUUID(),
                    BoatType.STANDARD,
                    TODAY.atTime(9, 30).atZone(LISBON).toInstant(),
                    RulesOfUse.DEFAULT.maxTripMinutes(),
                    1)));

    assertThatThrownBy(() -> serviceAt("10:00").unlock(CUSTOMER, CODE, 1))
        .isInstanceOf(ActiveBoatExistsException.class);
    verifyNoInteractions(boatControl, deposits);
  }

  private void aReservationOfAnotherBoat() {
    when(reservations.findByCustomerIdAndStatus(CUSTOMER, ReservationStatus.ACTIVE))
        .thenReturn(
            Optional.of(
                Reservation.start(
                    CUSTOMER,
                    UUID.randomUUID(),
                    BoatType.STANDARD,
                    TODAY.atTime(9, 55).atZone(LISBON).toInstant())));
  }

  @ParameterizedTest
  @CsvSource({"AVAILABLE", "CHARGING", "REPAIR_REQUIRED", "RESERVED"})
  void aUserWithAReservationIsToldToUseTheBoatTheyReserved(BoatState state) {
    Boat boat = boatBehindTheCode(BoatType.STANDARD, state, BATTERY_PERCENT);
    lenient()
        .when(reservations.findByBoatIdAndStatus(boat.id(), ReservationStatus.ACTIVE))
        .thenReturn(
            List.of(
                Reservation.start(
                    OTHER_CUSTOMER,
                    boat.id(),
                    BoatType.STANDARD,
                    TODAY.atTime(9, 55).atZone(LISBON).toInstant())));
    aReservationOfAnotherBoat();

    assertThatThrownBy(() -> serviceAt("10:00").unlock(CUSTOMER, CODE, 1))
        .isInstanceOf(NotTheReservedBoatException.class)
        .hasMessage("This code is not valid. Scan or type the code of the boat you reserved.");
    verifyNoInteractions(boatControl, deposits);
  }

  @Test
  void aUserWithAReservationOfAnotherBoatCannotUnlockThisOne() {
    availableBoat();
    when(reservations.findByCustomerIdAndStatus(CUSTOMER, ReservationStatus.ACTIVE))
        .thenReturn(
            Optional.of(
                Reservation.start(
                    CUSTOMER,
                    UUID.randomUUID(),
                    BoatType.STANDARD,
                    TODAY.atTime(9, 55).atZone(LISBON).toInstant())));

    assertThatThrownBy(() -> serviceAt("10:00").unlock(CUSTOMER, CODE, 1))
        .isInstanceOf(NotTheReservedBoatException.class);
    verifyNoInteractions(boatControl, deposits);
  }

  @Test
  void aReservationThatChangedMeanwhileIsRefusedAsEnded() {
    Boat boat = boatBehindTheCode(BoatType.STANDARD, BoatState.RESERVED, BATTERY_PERCENT);
    reservationOf(CUSTOMER, boat, "09:55");
    when(reservations.saveAndFlush(any(Reservation.class)))
        .thenThrow(
            new org.springframework.orm.ObjectOptimisticLockingFailureException(
                Reservation.class, "reservation-id"));

    assertThatThrownBy(() -> serviceAt("10:00").unlock(CUSTOMER, CODE, 1))
        .isInstanceOf(ReservationNotActiveException.class);
    verifyNoInteractions(boatControl, deposits);
  }

  @Test
  void anOverdueReservationOfAnotherBoatExpiresInsteadOfBlockingTheUnlock() {
    availableBoat();
    Reservation overdue =
        Reservation.start(
            CUSTOMER,
            UUID.randomUUID(),
            BoatType.STANDARD,
            TODAY.atTime(9, 40).atZone(LISBON).toInstant());
    when(reservations.findByCustomerIdAndStatus(CUSTOMER, ReservationStatus.ACTIVE))
        .thenReturn(Optional.of(overdue));

    serviceAt("10:00").unlock(CUSTOMER, CODE, 1);

    verify(reservationService).expire(overdue.id());
    verify(boatControl).unlock(BOAT_CODE);
  }

  @Test
  void aSecondTripStoredMeanwhileIsRefused() {
    availableBoat();
    when(trips.saveAndFlush(any(Trip.class)))
        .thenThrow(
            new org.springframework.dao.DataIntegrityViolationException(
                "duplicate",
                new org.hibernate.exception.ConstraintViolationException(
                    "duplicate", null, UnlockService.ONE_TRIP_IN_PROGRESS_PER_CUSTOMER)));

    assertThatThrownBy(() -> serviceAt("10:00").unlock(CUSTOMER, CODE, 1))
        .isInstanceOf(ActiveBoatExistsException.class);
    verifyNoInteractions(boatControl, deposits);
  }

  @Test
  void withoutAReservationTheDriverMustBeOldEnough() {
    boatBehindTheCode(BoatType.XL, BoatState.AVAILABLE, BATTERY_PERCENT);
    when(profiles.profileOf(CUSTOMER)).thenReturn(new CustomerProfile(TODAY.minusYears(20)));

    assertRefusedBy(serviceAt("10:00"), 1, "BR1");
  }

  @Test
  void withTheirReservationTheDriverIsNotCheckedForAgeAgain() {
    Boat boat = boatBehindTheCode(BoatType.XL, BoatState.RESERVED, BATTERY_PERCENT);
    reservationOf(CUSTOMER, boat, "09:55");
    lenient()
        .when(profiles.profileOf(CUSTOMER))
        .thenReturn(new CustomerProfile(TODAY.minusYears(20)));

    serviceAt("10:00").unlock(CUSTOMER, CODE, 1);

    verify(boatControl).unlock(BOAT_CODE);
  }

  @Test
  void anAccountWithoutAValidCardOrWithDebtIsRefused() {
    availableBoat();
    doThrow(new ReserveOrUnlockRefusedException("No valid payment method."))
        .when(customers)
        .requireCanReserveOrUnlock(CUSTOMER);

    assertRefusedBy(serviceAt("10:00"), 1, "BR2");
  }

  @Test
  void theirReservationStillNeedsAValidCard() {
    Boat boat = boatBehindTheCode(BoatType.STANDARD, BoatState.RESERVED, BATTERY_PERCENT);
    reservationOf(CUSTOMER, boat, "09:55");
    doThrow(new ReserveOrUnlockRefusedException("Pending debt."))
        .when(customers)
        .requireCanReserveOrUnlock(CUSTOMER);

    assertRefusedBy(serviceAt("10:00"), 1, "BR2");
  }

  @ParameterizedTest
  @CsvSource({"STANDARD, 5, true", "STANDARD, 6, false", "XL, 10, true", "XL, 11, false"})
  void theNumberOfPassengersCannotExceedTheCapacity(
      BoatType type, int passengers, boolean unlocked) {
    boatBehindTheCode(type, BoatState.AVAILABLE, BATTERY_PERCENT);

    if (unlocked) {
      assertThat(serviceAt("10:00").unlock(CUSTOMER, CODE, passengers).trip().passengers())
          .isEqualTo(passengers);
    } else {
      assertRefusedBy(serviceAt("10:00"), passengers, "BR4");
    }
  }

  @ParameterizedTest
  @CsvSource({"07:59, false", "08:00, true", "21:59, true", "21:59:59, true", "22:00, false"})
  void boatsAreUnlockedOnlyWithinOperatingHours(String time, boolean unlocked) {
    availableBoat();

    if (unlocked) {
      serviceAt(time).unlock(CUSTOMER, CODE, 1);
      verify(boatControl).unlock(BOAT_CODE);
    } else {
      assertRefusedBy(serviceAt(time), 1, "BR6");
    }
  }

  @Test
  @Requirement("BRK-55")
  void aDeclinedDepositSendsNoCommand() {
    availableBoat();
    doThrow(new DepositDeclinedException("declined"))
        .when(deposits)
        .hold(eq(CUSTOMER), any(UUID.class), eq(BoatType.STANDARD));

    assertThatThrownBy(() -> serviceAt("10:00").unlock(CUSTOMER, CODE, 1))
        .isInstanceOf(DepositDeclinedException.class);
    verifyNoInteractions(boatControl);
  }

  @Test
  @Requirement("BRK-55")
  void aBoatThatDoesNotAnswerReleasesTheDeposit() {
    availableBoat();
    doThrow(new BoatCommandTimeoutException(BOAT_CODE, "unlock"))
        .when(boatControl)
        .unlock(BOAT_CODE);

    assertThatThrownBy(() -> serviceAt("10:00").unlock(CUSTOMER, CODE, 1))
        .isInstanceOf(BoatCommandTimeoutException.class);
    verify(deposits).settle(any(UUID.class), eq(0));
  }

  @Test
  @Requirement("BRK-55")
  void aBoatThatRefusesReleasesTheDeposit() {
    availableBoat();
    doThrow(new BoatCommandRejectedException(BOAT_CODE, "unlock", "LOW_BATTERY"))
        .when(boatControl)
        .unlock(BOAT_CODE);

    assertThatThrownBy(() -> serviceAt("10:00").unlock(CUSTOMER, CODE, 1))
        .isInstanceOf(BoatCommandRejectedException.class);
    verify(deposits).settle(any(UUID.class), eq(0));
  }
}
