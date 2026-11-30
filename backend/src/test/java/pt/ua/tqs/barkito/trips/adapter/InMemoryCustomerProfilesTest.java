package pt.ua.tqs.barkito.trips.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import pt.ua.tqs.barkito.trips.models.CustomerProfile;

class InMemoryCustomerProfilesTest {

  private final InMemoryCustomerProfiles profiles = new InMemoryCustomerProfiles();

  @Test
  void anUnknownCustomerIsAnEligibleAdult() {
    assertThat(profiles.profileOf("dev-end_user")).isEqualTo(CustomerProfile.eligibleAdult());
  }

  @Test
  void aRegisteredProfileIsReturnedForItsCustomerOnly() {
    CustomerProfile minor = new CustomerProfile(LocalDate.of(2010, 1, 1), true, 0);

    profiles.register("teen", minor);

    assertThat(profiles.profileOf("teen")).isEqualTo(minor);
    assertThat(profiles.profileOf("other")).isEqualTo(CustomerProfile.eligibleAdult());
  }
}
