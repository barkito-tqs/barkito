package pt.ua.tqs.barkito.bdd;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import pt.ua.tqs.barkito.accounts.application.CustomerService;
import pt.ua.tqs.barkito.accounts.models.Customer;
import pt.ua.tqs.barkito.accounts.models.ReserveOrUnlockRefusedException;
import pt.ua.tqs.barkito.accounts.models.Role;
import pt.ua.tqs.barkito.accounts.repository.CustomerRepository;

/**
 * Steps for save_payment_method.feature (US-16, BRK-54). Each scenario has an end user of its own,
 * because the in-memory accounts are shared by every scenario.
 */
public class SavePaymentMethodSteps {

  private static final String PATH = "/api/v1/payment-method";
  private static final BigDecimal CENTS_PER_EURO = BigDecimal.valueOf(100);

  @Autowired private MockMvc mockMvc;

  @Autowired private DevTokens devTokens;

  @Autowired private CustomerService customerService;

  @Autowired private CustomerRepository customerRepository;

  @Autowired private TestClock clock;

  private final String subject = "bdd-end-user-" + UUID.randomUUID();

  private MockHttpServletRequestBuilder asEndUser(MockHttpServletRequestBuilder request) {
    return request.header(HttpHeaders.AUTHORIZATION, devTokens.bearer(Role.END_USER, subject));
  }

  @Given("an end user without a saved card")
  public void anEndUserWithoutASavedCard() throws Exception {
    mockMvc
        .perform(asEndUser(get(PATH)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.card").isEmpty());
  }

  @Given("an end user with a saved card")
  public void anEndUserWithASavedCard() throws Exception {
    theEndUserSavesACard();
  }

  @Given("an end user with a saved card and a debt of {bigdecimal} €")
  public void anEndUserWithADebt(BigDecimal debtEuros) throws Exception {
    theEndUserSavesACard();
    Customer saved = customerService.findOrRegister(subject);
    int debtCents = debtEuros.multiply(CENTS_PER_EURO).intValueExact();
    customerRepository.save(
        Customer.restore(
            saved.id(),
            subject,
            saved.name(),
            saved.email(),
            saved.birthDate(),
            saved.createdAt(),
            saved.gatewayCustomerId(),
            saved.paymentMethodId(),
            saved.paymentMethodExpiry(),
            debtCents));
  }

  /**
   * BR2: the card's expiry month is set directly, as the fake gateway's test card never expires.
   */
  @Given("an end user with a saved card that expires in {int}-{int}")
  public void anEndUserWithACardThatExpires(int year, int month) throws Exception {
    theEndUserSavesACard();
    Customer saved = customerService.findOrRegister(subject);
    customerRepository.save(
        Customer.restore(
            saved.id(),
            subject,
            saved.name(),
            saved.email(),
            saved.birthDate(),
            saved.createdAt(),
            saved.gatewayCustomerId(),
            saved.paymentMethodId(),
            YearMonth.of(year, month),
            saved.debtCents()));
  }

  @Given("today is {int}-{int}-{int}")
  public void todayIs(int year, int month, int day) {
    clock.set(LocalDate.of(year, month, day).atStartOfDay(clock.getZone()).toInstant());
  }

  @When("the end user saves a card")
  public void theEndUserSavesACard() throws Exception {
    String setup =
        mockMvc
            .perform(asEndUser(post(PATH + "/setup-intent")))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    String setupId = JsonPath.read(setup, "$.setupId");
    mockMvc
        .perform(
            asEndUser(put(PATH))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"setupId\":\"" + setupId + "\"}"))
        .andExpect(status().isOk());
  }

  @When("the end user removes the card")
  public void theEndUserRemovesTheCard() throws Exception {
    mockMvc.perform(asEndUser(delete(PATH))).andExpect(status().isNoContent());
  }

  @Then("the end user's card is a {string} ending in {string}")
  public void theCardIs(String brand, String last4) throws Exception {
    mockMvc
        .perform(asEndUser(get(PATH)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.card.brand").value(brand))
        .andExpect(jsonPath("$.card.last4").value(last4));
  }

  @Then("the end user has no saved card")
  public void theEndUserHasNoSavedCard() throws Exception {
    anEndUserWithoutASavedCard();
  }

  private void theEndUserCanReserveOrUnlock() {
    assertThatCode(() -> customerService.requireCanReserveOrUnlock(subject))
        .doesNotThrowAnyException();
  }

  private void theEndUserCannotReserveOrUnlock() {
    assertThatThrownBy(() -> customerService.requireCanReserveOrUnlock(subject))
        .isInstanceOf(ReserveOrUnlockRefusedException.class);
  }

  /** BR2, through the check that reserving (US-10) and unlocking (US-12) will call. */
  @Then("the end user {word} reserve or unlock a boat")
  public void theEndUserCanOrCannot(String outcome) {
    if ("can".equals(outcome)) {
      theEndUserCanReserveOrUnlock();
    } else {
      theEndUserCannotReserveOrUnlock();
    }
  }
}
