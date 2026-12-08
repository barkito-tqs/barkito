package pt.ua.tqs.barkito.trips.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.testcontainers.context.ImportTestcontainers;
import org.springframework.dao.DataIntegrityViolationException;
import pt.ua.tqs.barkito.PostgresTestcontainer;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.models.Dock;
import pt.ua.tqs.barkito.fleet.models.TestDocks;
import pt.ua.tqs.barkito.fleet.repository.BoatRepository;
import pt.ua.tqs.barkito.fleet.repository.DockRepository;
import pt.ua.tqs.barkito.trips.models.Reservation;
import pt.ua.tqs.barkito.trips.models.ReservationStatus;

@DataJpaTest
@ImportTestcontainers(PostgresTestcontainer.class)
@Requirement("BRK-50")
class ReservationRepositoryIT {

  private static final Instant TEN_O_CLOCK = Instant.parse("2026-12-01T10:00:00Z");

  @Autowired private ReservationRepository reservations;

  @Autowired private BoatRepository boats;

  @Autowired private DockRepository docks;

  private Dock dock;
  private String customer;

  @BeforeEach
  void aDockAndACustomerOfTheirOwn() {
    dock = docks.saveAndFlush(TestDocks.uniqueDock("Dock"));
    customer = "user-" + UUID.randomUUID();
  }

  private Boat aBoat() {
    String code = "B-" + UUID.randomUUID().toString().substring(0, 6);
    return boats.saveAndFlush(Boat.register(code, BoatType.STANDARD, dock.id()));
  }

  private Reservation active(String customerId) {
    return reservations.saveAndFlush(
        Reservation.start(customerId, aBoat().id(), BoatType.STANDARD, TEN_O_CLOCK));
  }

  private Reservation ended(String customerId, ReservationStatus status, String endedAt) {
    Instant end = Instant.parse(endedAt);
    return reservations.saveAndFlush(
        new Reservation(
            UUID.randomUUID(),
            customerId,
            aBoat().id(),
            BoatType.STANDARD,
            status,
            end.minus(Reservation.HOLD),
            end));
  }

  @Test
  void findsTheActiveReservationOfACustomer() {
    ended(customer, ReservationStatus.CANCELLED, "2026-12-01T09:05:00Z");
    ended(customer, ReservationStatus.EXPIRED, "2026-12-01T09:15:00Z");
    ended(customer, ReservationStatus.CONVERTED, "2026-12-01T09:20:00Z");
    active("rui-" + UUID.randomUUID());
    assertThat(reservations.findByCustomerIdAndStatus(customer, ReservationStatus.ACTIVE))
        .isEmpty();

    Reservation reservation = active(customer);

    assertThat(reservations.findByCustomerIdAndStatus(customer, ReservationStatus.ACTIVE))
        .contains(reservation);
    assertThat(reservation.expiresAt()).isEqualTo(TEN_O_CLOCK.plus(Reservation.HOLD));
  }

  @Test
  @Requirement("BRK-51")
  void findsTheExpiredReservationsMostRecentFirst() {
    Reservation morning = ended(customer, ReservationStatus.EXPIRED, "2026-12-01T09:15:00Z");
    Reservation noon = ended(customer, ReservationStatus.EXPIRED, "2026-12-01T12:15:00Z");
    ended(customer, ReservationStatus.CANCELLED, "2026-12-01T10:05:00Z");
    ended("rui-" + UUID.randomUUID(), ReservationStatus.EXPIRED, "2026-12-01T11:15:00Z");

    assertThat(
            reservations.findByCustomerIdAndStatusOrderByEndedAtDesc(
                customer, ReservationStatus.EXPIRED))
        .containsExactly(noon, morning);
  }

  @Test
  void refusesASecondActiveReservationForOneCustomer() {
    active(customer);

    assertThatThrownBy(() -> active(customer))
        .isInstanceOf(DataIntegrityViolationException.class)
        .cause()
        .isInstanceOfSatisfying(
            ConstraintViolationException.class,
            violation ->
                assertThat(violation.getConstraintName())
                    .isEqualTo("reservation_one_active_per_customer"));
  }

  @Test
  @Requirement("BRK-51")
  void allowsManyEndedReservationsForOneCustomer() {
    ended(customer, ReservationStatus.EXPIRED, "2026-12-01T09:15:00Z");
    ended(customer, ReservationStatus.EXPIRED, "2026-12-01T10:15:00Z");
    ended(customer, ReservationStatus.CANCELLED, "2026-12-01T11:05:00Z");
    ended(customer, ReservationStatus.CONVERTED, "2026-12-01T12:05:00Z");

    assertThat(reservations.findAll().stream().filter(r -> r.customerId().equals(customer)))
        .hasSize(4);
  }
}
