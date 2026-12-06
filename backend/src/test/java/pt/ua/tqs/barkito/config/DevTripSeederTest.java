package pt.ua.tqs.barkito.config;

import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pt.ua.tqs.barkito.accounts.application.CustomerService;
import pt.ua.tqs.barkito.fleet.repository.BerthRepository;
import pt.ua.tqs.barkito.fleet.repository.BoatRepository;
import pt.ua.tqs.barkito.payments.application.DepositService;
import pt.ua.tqs.barkito.payments.port.PaymentGateway;
import pt.ua.tqs.barkito.trips.models.TripRules;
import pt.ua.tqs.barkito.trips.repository.TripRepository;

@ExtendWith(MockitoExtension.class)
class DevTripSeederTest {

  @Mock private BoatRepository boats;

  @Mock private BerthRepository berths;

  @Mock private TripRepository trips;

  @Mock private CustomerService customers;

  @Mock private DepositService deposits;

  /** Not the fake: Stripe, because the dev profile runs with STRIPE_SECRET_KEY set. */
  @Mock private PaymentGateway stripe;

  @Test
  void seedsNothingWhenTheDepositWouldGoToARealGateway() {
    DevTripSeeder seeder =
        new DevTripSeeder(
            boats,
            berths,
            trips,
            customers,
            deposits,
            stripe,
            Clock.systemUTC(),
            TripRules.DEFAULT);

    seeder.run(null);

    verifyNoInteractions(boats, berths, trips, customers, deposits);
  }
}
