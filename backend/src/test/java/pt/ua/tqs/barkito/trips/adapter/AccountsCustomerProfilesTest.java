package pt.ua.tqs.barkito.trips.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pt.ua.tqs.barkito.accounts.application.CustomerService;
import pt.ua.tqs.barkito.accounts.models.Customer;
import pt.ua.tqs.barkito.trips.models.CustomerProfile;

@ExtendWith(MockitoExtension.class)
@Requirement("BRK-47")
class AccountsCustomerProfilesTest {

  private static final String SUBJECT = "6f1c2a52-0000-4000-8000-000000000001";

  @Mock private CustomerService customers;

  @Test
  void theProfileHoldsTheBirthDateStoredOnTheAccount() {
    when(customers.find(SUBJECT))
        .thenReturn(
            Customer.register(
                SUBJECT,
                "Ana Silva",
                "ana@example.com",
                LocalDate.of(2009, 12, 31),
                Instant.parse("2026-11-05T10:15:30Z")));

    CustomerProfile profile = new AccountsCustomerProfiles(customers).profileOf(SUBJECT);

    assertThat(profile.birthDate()).isEqualTo(LocalDate.of(2009, 12, 31));
  }
}
