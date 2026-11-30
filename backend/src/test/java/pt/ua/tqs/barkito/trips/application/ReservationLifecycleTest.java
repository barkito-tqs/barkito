package pt.ua.tqs.barkito.trips.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import pt.ua.tqs.barkito.accounts.application.CustomerService;
import pt.ua.tqs.barkito.bdd.TestClock;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStateChanged;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatTransitionRefusedException;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.trips.models.CustomerProfile;
import pt.ua.tqs.barkito.trips.models.Reservation;
import pt.ua.tqs.barkito.trips.models.ReservationEndReason;
import pt.ua.tqs.barkito.trips.models.ReservationEnded;
import pt.ua.tqs.barkito.trips.models.ReservationStatus;
import pt.ua.tqs.barkito.trips.port.CustomerProfiles;
import pt.ua.tqs.barkito.trips.repository.InMemoryReservationRepository;

/** US-11: cancelling, expiring and fault-cancelling reservations, with the hold fee (BR8–BR10). */
@ExtendWith(MockitoExtension.class)
class ReservationLifecycleTest {

  private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
  private static final String ANA = "ana";
  private static final String RUI = "rui";

  @Mock private BoatService boats;
  @Mock private CustomerProfiles profiles;
  @Mock private CustomerService customers;
  @Mock private ApplicationEventPublisher events;

  private final InMemoryReservationRepository reservations = new InMemoryReservationRepository();
  private final TestClock clock = new TestClock(LISBON);
  private ReservationService service;

  @BeforeEach
  void tenOClockWithAnEligibleAdult() {
    clock.set(LocalDate.of(2026, 12, 1).atTime(10, 0).atZone(LISBON).toInstant());
    lenient().when(profiles.profileOf(any())).thenReturn(CustomerProfile.eligibleAdult());
    service = new ReservationService(reservations, boats, profiles, customers, clock, events);
  }

  private Boat availableBoat(BoatType type) {
    BoatStatus status = new BoatStatus(80, UUID.randomUUID(), null, true, false, List.of());
    Boat boat =
        Boat.restore(
            UUID.randomUUID(), "B-12", type, UUID.randomUUID(), BoatState.AVAILABLE, status);
    lenient().when(boats.findById(boat.id())).thenReturn(Optional.of(boat));
    lenient().when(boats.reserve(boat.id())).thenReturn(in(boat, BoatState.RESERVED));
    return boat;
  }

  private static Boat in(Boat boat, BoatState state) {
    return Boat.restore(
        boat.id(), boat.code(), boat.type(), boat.homeDockId(), state, boat.status().orElse(null));
  }

  private Reservation reserve(String customer, BoatType type) {
    return service.reserve(customer, availableBoat(type).id());
  }

  private void advance(Duration duration) {
    clock.set(clock.instant().plus(duration));
  }

  private ReservationEnded lastEvent() {
    ArgumentCaptor<ReservationEnded> event = ArgumentCaptor.forClass(ReservationEnded.class);
    verify(events).publishEvent(event.capture());
    return event.getValue();
  }

  @Test
  void cancellingChargesTheStartedMinutesAndReleasesTheBoat() {
    Reservation reservation = reserve(ANA, BoatType.STANDARD);
    advance(Duration.ofMinutes(4).plusSeconds(20));

    Reservation cancelled = service.cancel(ANA, reservation.id());

    assertThat(cancelled.status()).isEqualTo(ReservationStatus.CANCELLED);
    assertThat(cancelled.holdFeeCents()).isEqualTo(125);
    verify(boats).release(reservation.boatId());
    ReservationEnded event = lastEvent();
    assertThat(event.holdFeeCents()).isEqualTo(125);
    assertThat(event.endReason()).isEqualTo(ReservationEndReason.CANCELLED_BY_USER);
    assertThat(event.customerId()).isEqualTo(ANA);
  }

  @Test
  void cancellingAfterTheHoldExpiresInstead() {
    Reservation reservation = reserve(ANA, BoatType.STANDARD);
    advance(Duration.ofMinutes(15));

    Reservation ended = service.cancel(ANA, reservation.id());

    assertThat(ended.status()).isEqualTo(ReservationStatus.EXPIRED);
    assertThat(ended.holdFeeCents()).isEqualTo(375);
  }

  @Test
  void cancellingAnotherCustomersReservationIsNotFound() {
    Reservation reservation = reserve(ANA, BoatType.STANDARD);

    assertThatThrownBy(() -> service.cancel(RUI, reservation.id()))
        .isInstanceOf(ReservationNotFoundException.class);
    assertThat(service.current(ANA)).contains(reservation);
  }

  @Test
  void cancellingAnUnknownReservationIsNotFound() {
    UUID unknown = UUID.randomUUID();

    assertThatThrownBy(() -> service.cancel(ANA, unknown))
        .isInstanceOf(ReservationNotFoundException.class);
  }

  @Test
  void cancellingAnEndedReservationIsRefused() {
    Reservation reservation = reserve(ANA, BoatType.STANDARD);
    advance(Duration.ofMinutes(1));
    service.cancel(ANA, reservation.id());

    assertThatThrownBy(() -> service.cancel(ANA, reservation.id()))
        .isInstanceOf(ReservationNotActiveException.class);
    verify(events, times(1)).publishEvent(any(ReservationEnded.class));
  }

  @Test
  void expireDueExpiresOnlyReservationsAtTheirExpiry() {
    Reservation first = reserve(ANA, BoatType.XL);
    advance(Duration.ofMinutes(5));
    Reservation second = reserve(RUI, BoatType.STANDARD);
    advance(Duration.ofMinutes(10));

    List<Reservation> expired = service.expireDue();

    assertThat(expired)
        .singleElement()
        .satisfies(
            r -> {
              assertThat(r.id()).isEqualTo(first.id());
              assertThat(r.status()).isEqualTo(ReservationStatus.EXPIRED);
              assertThat(r.holdFeeCents()).isEqualTo(750);
              assertThat(r.endedAt()).isEqualTo(first.expiresAt());
            });
    assertThat(service.current(RUI)).contains(second);
    verify(boats).release(first.boatId());
  }

  @Test
  void stillHeldOneSecondBeforeTheExpiry() {
    Reservation reservation = reserve(ANA, BoatType.STANDARD);
    advance(Duration.ofMinutes(14).plusSeconds(59));

    assertThat(service.current(ANA)).contains(reservation);
  }

  @Test
  void currentExpiresADueReservationFirst() {
    reserve(ANA, BoatType.STANDARD);
    advance(Duration.ofMinutes(15));

    assertThat(service.current(ANA)).isEmpty();
    assertThat(service.latest(ANA))
        .hasValueSatisfying(r -> assertThat(r.status()).isEqualTo(ReservationStatus.EXPIRED));
  }

  @Test
  void twoRealExpiriesBlockTheNextReservation() {
    reserve(ANA, BoatType.STANDARD);
    advance(Duration.ofMinutes(15));
    service.expireDue();
    reserve(ANA, BoatType.STANDARD);
    advance(Duration.ofMinutes(15));
    service.expireDue();

    assertThatThrownBy(() -> reserve(ANA, BoatType.STANDARD))
        .isInstanceOfSatisfying(
            ReservationRefusedException.class, e -> assertThat(e.rule()).isEqualTo("BR9"));
  }

  @Test
  void oneRealExpiryDoesNotBlock() {
    reserve(ANA, BoatType.STANDARD);
    advance(Duration.ofMinutes(15));
    service.expireDue();

    assertThat(reserve(ANA, BoatType.STANDARD).status()).isEqualTo(ReservationStatus.ACTIVE);
  }

  @Test
  void reservingAgainRightAfterTheExpiryDoesNotWaitForTheJob() {
    Reservation first = reserve(ANA, BoatType.STANDARD);
    advance(Duration.ofMinutes(15));

    Reservation second = reserve(ANA, BoatType.STANDARD);

    assertThat(second.status()).isEqualTo(ReservationStatus.ACTIVE);
    assertThat(reservations.findById(first.id()))
        .map(Reservation::status)
        .contains(ReservationStatus.EXPIRED);
  }

  @Test
  void aFaultOnTheReservedBoatCancelsWithNoFee() {
    Boat boat = availableBoat(BoatType.XL);
    Reservation reservation = service.reserve(ANA, boat.id());
    advance(Duration.ofMinutes(7));

    service.onBoatStateChanged(
        new BoatStateChanged(in(boat, BoatState.REPAIR_REQUIRED), BoatState.RESERVED));

    assertThat(service.latest(ANA))
        .hasValueSatisfying(
            r -> {
              assertThat(r.id()).isEqualTo(reservation.id());
              assertThat(r.status()).isEqualTo(ReservationStatus.CANCELLED);
              assertThat(r.endReason()).isEqualTo(ReservationEndReason.BOAT_FAULT);
              assertThat(r.holdFeeCents()).isZero();
            });
    verify(boats, never()).release(any());
    assertThat(lastEvent().holdFeeCents()).isZero();
  }

  @Test
  void otherStateChangesAreIgnored() {
    Boat boat = availableBoat(BoatType.STANDARD);
    Reservation reservation = service.reserve(ANA, boat.id());

    service.onBoatStateChanged(
        new BoatStateChanged(in(boat, BoatState.RESERVED), BoatState.AVAILABLE));

    assertThat(service.current(ANA)).contains(reservation);
  }

  @Test
  void expiringABoatThatIsNoLongerReservedStillEndsTheReservation() {
    Reservation reservation = reserve(ANA, BoatType.STANDARD);
    when(boats.release(reservation.boatId()))
        .thenThrow(new BoatTransitionRefusedException("B-12 is REPAIR_REQUIRED"));
    advance(Duration.ofMinutes(15));

    List<Reservation> expired = service.expireDue();

    assertThat(expired)
        .singleElement()
        .extracting(Reservation::status)
        .isEqualTo(ReservationStatus.EXPIRED);
  }

  @Test
  void aRefusedBoatChangeLeavesNoReservation() {
    Boat boat = availableBoat(BoatType.STANDARD);
    when(boats.reserve(boat.id())).thenThrow(new BoatTransitionRefusedException("taken"));

    assertThatThrownBy(() -> service.reserve(ANA, boat.id()))
        .isInstanceOf(BoatTransitionRefusedException.class);
    assertThat(service.current(ANA)).isEmpty();
    assertThat(service.latest(ANA)).isEmpty();
  }

  @Test
  @Timeout(10)
  void cancellingWhileTheBoatIsStillBeingReservedIsRefused() throws Exception {
    Boat boat = availableBoat(BoatType.STANDARD);
    CountDownLatch boatChanging = new CountDownLatch(1);
    CountDownLatch letTheBoatChange = new CountDownLatch(1);
    when(boats.reserve(boat.id()))
        .thenAnswer(
            call -> {
              boatChanging.countDown();
              letTheBoatChange.await();
              return in(boat, BoatState.RESERVED);
            });
    ExecutorService pool = Executors.newSingleThreadExecutor();
    try {
      Future<Reservation> reserving = pool.submit(() -> service.reserve(ANA, boat.id()));
      boatChanging.await();
      UUID id = reservations.findActiveByCustomer(ANA).orElseThrow().id();

      assertThatThrownBy(() -> service.cancel(ANA, id))
          .isInstanceOf(ReservationPendingException.class);

      letTheBoatChange.countDown();
      assertThat(reserving.get().status()).isEqualTo(ReservationStatus.ACTIVE);
      assertThat(service.current(ANA)).map(Reservation::id).contains(id);
      verify(boats, never()).release(any());
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  void aFaultWhileTheBoatIsBeingReservedEndsTheReservationOnceItIsReserved() {
    Boat boat = availableBoat(BoatType.STANDARD);
    Boat broken = in(boat, BoatState.REPAIR_REQUIRED);
    when(boats.findById(boat.id())).thenReturn(Optional.of(boat), Optional.of(broken));
    when(boats.reserve(boat.id()))
        .thenAnswer(
            call -> {
              service.onBoatStateChanged(new BoatStateChanged(broken, BoatState.RESERVED));
              return in(boat, BoatState.RESERVED);
            });

    Reservation answered = service.reserve(ANA, boat.id());

    assertThat(answered.endReason()).isEqualTo(ReservationEndReason.BOAT_FAULT);
    assertThat(service.current(ANA)).isEmpty();
    assertThat(service.latest(ANA))
        .hasValueSatisfying(
            r -> {
              assertThat(r.endReason()).isEqualTo(ReservationEndReason.BOAT_FAULT);
              assertThat(r.holdFeeCents()).isZero();
            });
  }

  @Test
  void anUnexpectedFailureToFreeTheBoatStillEndsEveryDueReservationAndAnnouncesItsFee() {
    Reservation ana = reserve(ANA, BoatType.STANDARD);
    Reservation rui = reserve(RUI, BoatType.XL);
    when(boats.release(any())).thenThrow(new IllegalStateException("fleet store down"));
    advance(Duration.ofMinutes(15));

    List<Reservation> expired = service.expireDue();

    assertThat(expired).extracting(Reservation::id).containsExactlyInAnyOrder(ana.id(), rui.id());
    verify(events, times(2)).publishEvent(any(ReservationEnded.class));
  }

  @Test
  void anUnexpectedFailureToFreeTheBoatStillCancels() {
    Reservation reservation = reserve(ANA, BoatType.STANDARD);
    when(boats.release(any())).thenThrow(new IllegalStateException("fleet store down"));
    advance(Duration.ofMinutes(2));

    Reservation cancelled = service.cancel(ANA, reservation.id());

    assertThat(cancelled.holdFeeCents()).isEqualTo(50);
    assertThat(lastEvent().holdFeeCents()).isEqualTo(50);
  }
}
