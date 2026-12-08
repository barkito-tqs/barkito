package pt.ua.tqs.barkito.trips.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import pt.ua.tqs.barkito.accounts.application.CustomerService;
import pt.ua.tqs.barkito.accounts.models.ReserveOrUnlockRefusedException;
import pt.ua.tqs.barkito.fleet.application.BoatNotFoundException;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.payments.application.HoldFeeService;
import pt.ua.tqs.barkito.rules.application.RulesService;
import pt.ua.tqs.barkito.rules.models.RulesOfUse;
import pt.ua.tqs.barkito.trips.models.CustomerProfile;
import pt.ua.tqs.barkito.trips.models.Reservation;
import pt.ua.tqs.barkito.trips.models.ReservationStatus;
import pt.ua.tqs.barkito.trips.models.Trip;
import pt.ua.tqs.barkito.trips.models.TripStatus;
import pt.ua.tqs.barkito.trips.port.CustomerProfiles;
import pt.ua.tqs.barkito.trips.repository.ReservationRepository;
import pt.ua.tqs.barkito.trips.repository.TripRepository;

@ExtendWith(MockitoExtension.class)
@Requirement("BRK-50")
class ReservationServiceTest {

  private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
  private static final LocalDate TODAY = LocalDate.of(2026, 11, 29);
  private static final String CUSTOMER = "dev-end_user";

  @Mock private ReservationRepository reservations;

  @Mock private BoatService boats;

  @Mock private CustomerProfiles profiles;

  @Mock private CustomerService customers;

  @Mock private HoldFeeService holdFees;

  @Mock private TripRepository trips;

  @Mock private ApplicationEventPublisher events;

  @Mock private RulesService rulesOfUse;

  private Boat standard;

  @BeforeEach
  void anEligibleAdultAndAnAvailableBoat() {
    standard = boatIn(BoatType.STANDARD, BoatState.AVAILABLE, 80);
    lenient()
        .when(profiles.profileOf(CUSTOMER))
        .thenReturn(new CustomerProfile(LocalDate.of(1990, 1, 1)));
    lenient().when(reservations.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));
    lenient().when(rulesOfUse.current()).thenReturn(RulesOfUse.DEFAULT);
  }

  private static Boat boatIn(BoatType type, BoatState state, int batteryPercent) {
    BoatStatus status =
        new BoatStatus(batteryPercent, UUID.randomUUID(), null, true, false, List.of());
    return Boat.restore(UUID.randomUUID(), "R-01", type, UUID.randomUUID(), state, status);
  }

  private ReservationService serviceAt(String time) {
    ZonedDateTime now = TODAY.atTime(LocalTime.parse(time)).atZone(LISBON);
    return new ReservationService(
        reservations,
        boats,
        profiles,
        customers,
        holdFees,
        trips,
        Clock.fixed(now.toInstant(), LISBON),
        events,
        rulesOfUse);
  }

  private void boatExists(Boat boat) {
    when(boats.findById(boat.id())).thenReturn(Optional.of(boat));
    lenient()
        .when(boats.reserve(boat.id()))
        .thenReturn(
            Boat.restore(
                boat.id(),
                boat.code(),
                boat.type(),
                boat.homeDockId(),
                BoatState.RESERVED,
                boat.status().orElse(null)));
  }

  private void customerIs(CustomerProfile profile) {
    when(profiles.profileOf(CUSTOMER)).thenReturn(profile);
  }

  private static CustomerProfile aged(int years) {
    return new CustomerProfile(TODAY.minusYears(years));
  }

  private static Reservation expiredAt(LocalDateTime localEnd) {
    var start = localEnd.minus(Reservation.HOLD).atZone(LISBON).toInstant();
    return new Reservation(
        UUID.randomUUID(),
        CUSTOMER,
        UUID.randomUUID(),
        BoatType.STANDARD,
        ReservationStatus.EXPIRED,
        start,
        localEnd.atZone(LISBON).toInstant());
  }

  private void assertRefusedBy(ReservationService service, Boat boat, String rule) {
    assertThatThrownBy(() -> service.reserve(CUSTOMER, boat.id()))
        .isInstanceOfSatisfying(
            ReservationRefusedException.class, e -> assertThat(e.rule()).isEqualTo(rule));
    verify(boats, never()).reserve(any());
    verify(reservations, never()).saveAndFlush(any());
  }

  @Test
  @Requirement("BRK-57")
  void cancellingRecordsTheHoldFeeForPaymentsToCharge() {
    Reservation active =
        Reservation.start(
            CUSTOMER,
            standard.id(),
            BoatType.STANDARD,
            TODAY.atTime(10, 0).atZone(LISBON).toInstant());
    when(reservations.findById(active.id())).thenReturn(Optional.of(active));

    serviceAt("10:04:20").cancel(CUSTOMER, active.id());

    // BR8: 4 min 20 s is 5 started minutes of a STANDARD boat, 5 x 0.25 €
    verify(holdFees).recordPending(active.id(), CUSTOMER, 125);
  }

  @Test
  void aValidReservationReservesTheBoatAndSavesAnActiveReservation() {
    boatExists(standard);
    ReservationService service = serviceAt("10:00");

    Reservation reservation = service.reserve(CUSTOMER, standard.id());

    assertThat(reservation.status()).isEqualTo(ReservationStatus.ACTIVE);
    assertThat(reservation.customerId()).isEqualTo(CUSTOMER);
    assertThat(reservation.boatId()).isEqualTo(standard.id());
    assertThat(reservation.expiresAt()).isEqualTo(TODAY.atTime(10, 15).atZone(LISBON).toInstant());
    verify(boats).reserve(standard.id());
    verify(reservations).saveAndFlush(reservation);
  }

  @Test
  void anUnknownBoatIsNotFound() {
    UUID id = UUID.randomUUID();
    when(boats.findById(id)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> serviceAt("10:00").reserve(CUSTOMER, id))
        .isInstanceOf(BoatNotFoundException.class);
  }

  @Test
  void aBoatThatIsNotBookableIsRefusedWithoutTouchingIt() {
    Boat lowBattery = boatIn(BoatType.STANDARD, BoatState.AVAILABLE, 29);
    boatExists(lowBattery);

    assertThatThrownBy(() -> serviceAt("10:00").reserve(CUSTOMER, lowBattery.id()))
        .isInstanceOf(BoatNotBookableException.class);
    verify(boats, never()).reserve(any());
  }

  @Test
  void aCustomerWithAnActiveReservationCannotReserveAnotherBoat() {
    boatExists(standard);
    when(reservations.findByCustomerIdAndStatus(CUSTOMER, ReservationStatus.ACTIVE))
        .thenReturn(
            Optional.of(
                Reservation.start(
                    CUSTOMER,
                    UUID.randomUUID(),
                    BoatType.XL,
                    // still held at 10:00 (BR8): an older one would expire first (US-11)
                    TODAY.atTime(9, 55).atZone(LISBON).toInstant())));

    assertThatThrownBy(() -> serviceAt("10:00").reserve(CUSTOMER, standard.id()))
        .isInstanceOf(ActiveBoatExistsException.class);
    verify(boats, never()).reserve(any());
  }

  @Test
  void aCustomerOnATripCannotReserve() {
    boatExists(standard);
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

    assertThatThrownBy(() -> serviceAt("10:00").reserve(CUSTOMER, standard.id()))
        .isInstanceOf(ActiveBoatExistsException.class);
    verify(boats, never()).reserve(any());
  }

  @Test
  void theAccountIsLockedBeforeCheckingItsActiveBoat() {
    boatExists(standard);

    serviceAt("10:00").reserve(CUSTOMER, standard.id());

    InOrder order = inOrder(customers, reservations, trips);
    order.verify(customers).lockAccount(CUSTOMER);
    order.verify(trips).findByCustomerIdAndStatus(CUSTOMER, TripStatus.IN_PROGRESS);
  }

  @Test
  void aSecondReservationStoredMeanwhileIsRefused() {
    boatExists(standard);
    when(reservations.saveAndFlush(any()))
        .thenThrow(violationOf("reservation_one_active_per_customer"));

    assertThatThrownBy(() -> serviceAt("10:00").reserve(CUSTOMER, standard.id()))
        .isInstanceOf(ActiveBoatExistsException.class);
  }

  @Test
  void anotherIntegrityErrorIsNotMistakenForAnActiveBoat() {
    boatExists(standard);
    DataIntegrityViolationException other = violationOf("reservation_boat_id_fkey");
    when(reservations.saveAndFlush(any())).thenThrow(other);

    assertThatThrownBy(() -> serviceAt("10:00").reserve(CUSTOMER, standard.id())).isSameAs(other);
  }

  @Test
  void anIntegrityErrorWithoutAConstraintOrMessageIsRethrownAsItIs() {
    boatExists(standard);
    DataIntegrityViolationException unnamed =
        new DataIntegrityViolationException("could not execute statement", new SQLException());
    when(reservations.saveAndFlush(any())).thenThrow(unnamed);

    assertThatThrownBy(() -> serviceAt("10:00").reserve(CUSTOMER, standard.id())).isSameAs(unnamed);
  }

  /** What Spring raises when the database refuses a row because of the named constraint. */
  private static DataIntegrityViolationException violationOf(String constraint) {
    return new DataIntegrityViolationException(
        "could not execute statement",
        new ConstraintViolationException(
            "could not execute statement", new SQLException("refused"), constraint));
  }

  /**
   * BR2 itself (card and debt boundaries) is tested in CustomerTest; here, only that it applies.
   */
  @Test
  void anAccountThatCannotPayIsRefusedByBr2() {
    boatExists(standard);
    doThrow(new ReserveOrUnlockRefusedException("Add a payment method."))
        .when(customers)
        .requireCanReserveOrUnlock(CUSTOMER);

    assertRefusedBy(serviceAt("10:00"), standard, "BR2");
    verify(boats, never()).reserve(any());
  }

  @Test
  @Requirement("BRK-51")
  void oneExpiredReservationDoesNotBlock() {
    boatExists(standard);
    when(reservations.findByCustomerIdAndStatusOrderByEndedAtDesc(
            CUSTOMER, ReservationStatus.EXPIRED))
        .thenReturn(List.of(expiredAt(TODAY.atTime(9, 0))));

    assertThat(serviceAt("10:00").reserve(CUSTOMER, standard.id())).isNotNull();
  }

  @Test
  @Requirement("BRK-51")
  void twoExpiredWithin24HoursTheLatestTodayBlockUntilMidnight() {
    boatExists(standard);
    when(reservations.findByCustomerIdAndStatusOrderByEndedAtDesc(
            CUSTOMER, ReservationStatus.EXPIRED))
        .thenReturn(
            List.of(expiredAt(TODAY.atTime(9, 0)), expiredAt(TODAY.minusDays(1).atTime(18, 0))));

    assertRefusedBy(serviceAt("10:00"), standard, "BR9");
  }

  @Test
  @Requirement("BRK-51")
  void twoExpiredYesterdayNoLongerBlock() {
    boatExists(standard);
    when(reservations.findByCustomerIdAndStatusOrderByEndedAtDesc(
            CUSTOMER, ReservationStatus.EXPIRED))
        .thenReturn(
            List.of(
                expiredAt(TODAY.minusDays(1).atTime(9, 30)),
                expiredAt(TODAY.minusDays(1).atTime(9, 0))));

    assertThat(serviceAt("10:00").reserve(CUSTOMER, standard.id())).isNotNull();
  }

  @Test
  @Requirement("BRK-51")
  void twoExpiredMoreThan24HoursApartDoNotBlock() {
    boatExists(standard);
    when(reservations.findByCustomerIdAndStatusOrderByEndedAtDesc(
            CUSTOMER, ReservationStatus.EXPIRED))
        .thenReturn(
            List.of(expiredAt(TODAY.atTime(9, 0)), expiredAt(TODAY.minusDays(1).atTime(8, 59))));

    assertThat(serviceAt("10:00").reserve(CUSTOMER, standard.id())).isNotNull();
  }

  @ParameterizedTest(name = "at {0} -> accepted {1}")
  @CsvSource({"07:59:59, false", "08:00, true", "21:45, true", "21:45:59, true", "21:46, false"})
  void reservationsAreAcceptedFromOpeningUntil2145(String time, boolean accepted) {
    boatExists(standard);
    ReservationService service = serviceAt(time);

    if (accepted) {
      assertThat(service.reserve(CUSTOMER, standard.id())).isNotNull();
    } else {
      assertRefusedBy(service, standard, "BR6");
    }
  }

  @ParameterizedTest(name = "closing 20:00, at {0} -> accepted {1}")
  @CsvSource({"19:45, true", "19:46, false"})
  @Requirement("BRK-68")
  void reservationsCloseOneHoldBeforeTheClosingTheClientSet(String time, boolean accepted) {
    when(rulesOfUse.current())
        .thenReturn(
            RulesOfUse.of(
                90,
                LocalTime.of(8, 0),
                LocalTime.of(20, 0),
                Map.of(BoatType.STANDARD, 18, BoatType.XL, 21)));
    boatExists(standard);
    ReservationService service = serviceAt(time);

    if (accepted) {
      assertThat(service.reserve(CUSTOMER, standard.id())).isNotNull();
    } else {
      assertRefusedBy(service, standard, "BR6");
    }
  }

  @Test
  @Requirement("BRK-68")
  void theMinimumAgeIsTheOneTheClientSet() {
    when(rulesOfUse.current())
        .thenReturn(
            RulesOfUse.of(
                90,
                LocalTime.of(8, 0),
                LocalTime.of(22, 0),
                Map.of(BoatType.STANDARD, 20, BoatType.XL, 21)));
    boatExists(standard);
    customerIs(aged(19));

    assertRefusedBy(serviceAt("10:00"), standard, "BR1");
  }

  @ParameterizedTest(name = "{0} aged {1} -> accepted {2}")
  @CsvSource({"STANDARD, 17, false", "STANDARD, 18, true", "XL, 20, false", "XL, 21, true"})
  void theCustomerMustMeetTheMinimumAgeOfTheBoatType(BoatType type, int age, boolean accepted) {
    Boat boat = boatIn(type, BoatState.AVAILABLE, 80);
    boatExists(boat);
    customerIs(aged(age));
    ReservationService service = serviceAt("10:00");

    if (accepted) {
      assertThat(service.reserve(CUSTOMER, boat.id())).isNotNull();
    } else {
      assertRefusedBy(service, boat, "BR1");
    }
  }

  @Test
  void aCustomerWhoTurns18TodayCanReserveAStandardBoat() {
    boatExists(standard);
    customerIs(new CustomerProfile(LocalDate.of(2008, 11, 29)));

    assertThat(serviceAt("10:00").reserve(CUSTOMER, standard.id())).isNotNull();
  }

  @Test
  void aCustomerWhoTurns18TomorrowCannotReserveAStandardBoat() {
    boatExists(standard);
    customerIs(new CustomerProfile(LocalDate.of(2008, 11, 30)));

    assertRefusedBy(serviceAt("10:00"), standard, "BR1");
  }

  @Test
  void theCurrentReservationIsTheActiveOne() {
    Reservation active =
        Reservation.start(
            CUSTOMER, standard.id(), BoatType.STANDARD, TODAY.atStartOfDay(LISBON).toInstant());
    when(reservations.findByCustomerIdAndStatus(CUSTOMER, ReservationStatus.ACTIVE))
        .thenReturn(Optional.of(active));

    assertThat(serviceAt("10:00").current(CUSTOMER)).contains(active);
  }
}
