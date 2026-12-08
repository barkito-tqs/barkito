package pt.ua.tqs.barkito.config;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.tqs.barkito.accounts.application.CustomerService;
import pt.ua.tqs.barkito.accounts.models.EndUserProfile;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.repository.BoatRepository;
import pt.ua.tqs.barkito.payments.adapter.fake.FakePaymentGateway;
import pt.ua.tqs.barkito.payments.application.DepositService;
import pt.ua.tqs.barkito.payments.port.PaymentGateway;
import pt.ua.tqs.barkito.rules.application.RulesService;
import pt.ua.tqs.barkito.trips.models.Trip;
import pt.ua.tqs.barkito.trips.repository.TripRepository;

/**
 * Development data until unlocking (US-12) starts trips: the dev end user is on a trip on {@link
 * #BOAT_CODE}, with its deposit held, and the boat already reports being at Old Market, unlocked,
 * so the trip can be ended in a free berth there (US-13). Without an unlock transition, the boat is
 * stored IN_USE through the repository. Seeded once per database. Runs only with the {@code dev}
 * profile, and only with the fake payment gateway: with STRIPE_SECRET_KEY set, the deposit would go
 * to Stripe with a card that does not exist there.
 */
@Component
@Profile("dev")
@Order(DevDockSeeder.ORDER + 2)
public class DevTripSeeder implements ApplicationRunner {

  /** The id of the Keycloak user {@code user} (Ana Silva) in barkito-realm.json. */
  static final String DEV_END_USER = "92d0b955-6ff9-4b4e-b3de-84cd90a0fa73";

  static final String BOAT_CODE = "BK-T01";

  private static final Logger LOG = LoggerFactory.getLogger(DevTripSeeder.class);

  private static final UUID OLD_MARKET = UUID.fromString(DevDockSeeder.DOCKS.getFirst().id());

  private static final int BATTERY_PERCENT = 60;
  private static final Duration ON_THE_WATER_FOR = Duration.ofMinutes(10);
  private static final String ACCEPTING_CARD = "pm_fake_accept";
  private static final YearMonth CARD_EXPIRY = YearMonth.of(2034, 12);
  private static final EndUserProfile DEV_PROFILE =
      new EndUserProfile(DEV_END_USER, "Ana Silva", "user@barkito.test", LocalDate.of(1990, 5, 15));

  private final BoatRepository boats;
  private final TripRepository trips;
  private final CustomerService customers;
  private final DepositService deposits;
  private final PaymentGateway gateway;
  private final Clock clock;
  private final RulesService rulesOfUse;

  public DevTripSeeder(
      BoatRepository boats,
      TripRepository trips,
      CustomerService customers,
      DepositService deposits,
      PaymentGateway gateway,
      Clock clock,
      RulesService rulesOfUse) {
    this.boats = boats;
    this.trips = trips;
    this.customers = customers;
    this.deposits = deposits;
    this.gateway = gateway;
    this.clock = clock;
    this.rulesOfUse = rulesOfUse;
  }

  @Override
  @Transactional
  public void run(ApplicationArguments args) {
    if (!(gateway instanceof FakePaymentGateway)) {
      LOG.info("No trip seeded for the dev end user: the payment gateway is not the fake one.");
      return;
    }
    if (boats.existsByCode(BOAT_CODE)) {
      return;
    }
    BoatStatus atOldMarket =
        new BoatStatus(BATTERY_PERCENT, OLD_MARKET, null, false, false, List.of());
    Boat boat =
        boats.save(
            Boat.restore(
                UUID.randomUUID(),
                BOAT_CODE,
                BoatType.STANDARD,
                OLD_MARKET,
                BoatState.IN_USE,
                atOldMarket));
    customers.findOrRegister(DEV_PROFILE);
    customers.linkGatewayCustomer(DEV_END_USER, "cus_dev_" + DEV_END_USER);
    customers.savePaymentMethod(DEV_END_USER, ACCEPTING_CARD, CARD_EXPIRY);
    Trip trip =
        trips.save(
            Trip.start(
                DEV_END_USER,
                boat.id(),
                BoatType.STANDARD,
                clock.instant().minus(ON_THE_WATER_FOR),
                rulesOfUse.current().maxTripMinutes()));
    deposits.hold(DEV_END_USER, trip.id(), BoatType.STANDARD);
  }
}
