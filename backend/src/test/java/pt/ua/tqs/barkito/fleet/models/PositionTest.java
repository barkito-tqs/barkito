package pt.ua.tqs.barkito.fleet.models;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import org.junit.jupiter.api.Test;

@Requirement("BRK-53")
class PositionTest {

  private static final Position OLD_MARKET = new Position(40.641817, -8.66465);
  private static final Position WATERFRONT = new Position(40.636023, -8.6426);

  /** One degree of latitude is about 111.2 km on the mean Earth sphere. */
  private static final double ONE_DEGREE_OF_LATITUDE_METRES = 111_195;

  @Test
  void oneDegreeOfLatitudeIsAbout111Kilometres() {
    Position north = new Position(41.641817, -8.66465);

    assertThat(OLD_MARKET.distanceInMetresTo(north))
        .isCloseTo(ONE_DEGREE_OF_LATITUDE_METRES, within(10.0));
  }

  @Test
  void theOldMarketIsAbout2KilometresFromTheWaterfront() {
    assertThat(OLD_MARKET.distanceInMetresTo(WATERFRONT)).isBetween(1_900.0, 2_000.0);
  }
}
