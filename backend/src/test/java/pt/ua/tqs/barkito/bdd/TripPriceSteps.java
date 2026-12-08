package pt.ua.tqs.barkito.bdd;

import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.rules.models.RulesOfUse;
import pt.ua.tqs.barkito.trips.models.Reservation;
import pt.ua.tqs.barkito.trips.models.ReservationExpiredException;
import pt.ua.tqs.barkito.trips.models.ReservationStatus;
import pt.ua.tqs.barkito.trips.models.TripPrice;

/**
 * Steps for trip_price.feature (US-18, BRK-56) and the prices of overtime.feature (BRK-65). They
 * price trips and convert reservations directly, since there are no trips yet: unlocking (US-12)
 * and ending a trip (US-13) will call the same code.
 */
public class TripPriceSteps {

  private static final BigDecimal CENTS_PER_EURO = BigDecimal.valueOf(100);
  private static final Instant RESERVED_AT = Instant.parse("2026-12-01T10:00:00Z");

  private Reservation reservation;
  private ReservationExpiredException unlockRefusal;
  private TripPrice price;

  private static Duration minutesAndSeconds(String lasted) {
    String[] parts = lasted.split(":");
    return Duration.ofMinutes(Long.parseLong(parts[0])).plusSeconds(Long.parseLong(parts[1]));
  }

  private static BigDecimal euros(int cents) {
    return BigDecimal.valueOf(cents).divide(CENTS_PER_EURO);
  }

  @When("a trip on a {word} boat lasts {word}")
  public void aTripLasts(String type, String lasted) {
    price =
        TripPrice.of(
            BoatType.valueOf(type),
            minutesAndSeconds(lasted),
            RulesOfUse.DEFAULT.maxTripMinutes(),
            TripPrice.NO_HOLD_FEE);
  }

  @When("a trip on a {word} boat with a maximum of {int} minutes lasts {word}")
  public void aTripWithAMaximumLasts(String type, int maxMinutes, String lasted) {
    price =
        TripPrice.of(
            BoatType.valueOf(type), minutesAndSeconds(lasted), maxMinutes, TripPrice.NO_HOLD_FEE);
  }

  @Then(
      "the trip charges {bigdecimal} € to unlock, {int} minutes for {bigdecimal} € and {int}"
          + " minutes of overtime for {bigdecimal} €")
  public void theTripChargesApart(
      BigDecimal unlock, int normal, BigDecimal normalCost, int overtime, BigDecimal overtimeCost) {
    assertThat(euros(price.unlockCents())).isEqualByComparingTo(unlock);
    assertThat(price.normalMinutes()).isEqualTo(normal);
    assertThat(euros(price.minutesCents())).isEqualByComparingTo(normalCost);
    assertThat(price.overtimeMinutes()).isEqualTo(overtime);
    assertThat(euros(price.overtimeCents())).isEqualByComparingTo(overtimeCost);
  }

  @Given("a {word} boat is reserved")
  public void aBoatIsReserved(String type) {
    reservation =
        Reservation.start(
            "bdd-trip-price-user", UUID.randomUUID(), BoatType.valueOf(type), RESERVED_AT);
  }

  @When("the reserved boat is unlocked after {word} of hold")
  public void theReservedBoatIsUnlocked(String held) {
    try {
      reservation.convert(RESERVED_AT.plus(minutesAndSeconds(held)));
    } catch (ReservationExpiredException refused) {
      unlockRefusal = refused;
    }
  }

  @When("the trip on it lasts {word}")
  public void theTripOnItLasts(String lasted) {
    price =
        TripPrice.of(
            reservation.boatType(),
            minutesAndSeconds(lasted),
            RulesOfUse.DEFAULT.maxTripMinutes(),
            reservation.holdFeeCents());
  }

  @Then("the trip costs {bigdecimal} €")
  public void theTripCosts(BigDecimal expected) {
    assertThat(euros(price.totalCents())).isEqualByComparingTo(expected);
  }

  @Then("the unlock is refused and the reservation expires with a hold fee of {bigdecimal} €")
  public void theUnlockIsRefused(BigDecimal fee) {
    assertThat(unlockRefusal).isNotNull();
    assertThat(reservation.status()).isEqualTo(ReservationStatus.EXPIRED);
    assertThat(euros(reservation.holdFeeCents())).isEqualByComparingTo(fee);
  }
}
