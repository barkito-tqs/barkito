package pt.ua.tqs.barkito.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.context.ImportTestcontainers;
import pt.ua.tqs.barkito.PostgresTestcontainer;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.repository.BerthRepository;
import pt.ua.tqs.barkito.fleet.repository.BoatRepository;
import pt.ua.tqs.barkito.payments.models.PaymentKind;
import pt.ua.tqs.barkito.payments.repository.PaymentRepository;
import pt.ua.tqs.barkito.trips.models.Trip;
import pt.ua.tqs.barkito.trips.models.TripStatus;
import pt.ua.tqs.barkito.trips.repository.TripRepository;

/**
 * The dev profile is the default, so the application has already seeded the dev end user's trip at
 * startup, until unlocking (US-12) can start one.
 */
@SpringBootTest
@ImportTestcontainers(PostgresTestcontainer.class)
class DevTripSeederIT {

  @Autowired private DevTripSeeder seeder;

  @Autowired private TripRepository trips;

  @Autowired private BoatRepository boats;

  @Autowired private BerthRepository berths;

  @Autowired private PaymentRepository payments;

  private Trip seededTrip() {
    return trips
        .findByCustomerIdAndStatus(DevTripSeeder.DEV_END_USER, TripStatus.IN_PROGRESS)
        .orElseThrow();
  }

  @Test
  void theDevEndUserIsOnATripInABoatAtADockWithAFreeBerth() {
    seeder.run(null);

    Boat boat = boats.findById(seededTrip().boatId()).orElseThrow();
    assertThat(boat.code()).isEqualTo(DevTripSeeder.BOAT_CODE);
    assertThat(boat.state()).isEqualTo(BoatState.IN_USE);
    assertThat(boat.berthId()).isEmpty();
    UUID dock = boat.status().orElseThrow().dockId();
    assertThat(berths.countFreeBerthsPerDock())
        .anyMatch(free -> free.dockId().equals(dock) && free.freeBerths() > 0);
  }

  @Test
  void theDepositOfTheTripIsHeld() {
    seeder.run(null);

    assertThat(payments.findByTripIdAndKind(seededTrip().id(), PaymentKind.DEPOSIT)).isPresent();
  }

  @Test
  void runningTwiceSeedsOnce() {
    seeder.run(null);
    Trip first = seededTrip();

    seeder.run(null);

    assertThat(seededTrip()).isEqualTo(first);
  }
}
