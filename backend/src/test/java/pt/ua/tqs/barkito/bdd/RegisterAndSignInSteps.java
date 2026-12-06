package pt.ua.tqs.barkito.bdd;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import io.cucumber.java.After;
import io.cucumber.java.ParameterType;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;
import pt.ua.tqs.barkito.accounts.models.Customer;
import pt.ua.tqs.barkito.accounts.models.EndUserProfile;
import pt.ua.tqs.barkito.accounts.repository.CustomerRepository;

/**
 * Steps of register_and_sign_in.feature (US-01). The end user of each scenario has a subject of its
 * own, and the account the first request creates is removed afterwards. The first request goes to
 * an end-user endpoint, where the profile is created from the token (D8).
 */
public class RegisterAndSignInSteps {

  private static final String END_USER_ENDPOINT = "/api/v1/payment-method";
  private static final String OPERATOR_ENDPOINT = "/api/v1/boats";

  @Autowired private MockMvc mockMvc;

  @Autowired private DevTokens devTokens;

  @Autowired private CustomerRepository customers;

  private final String subject = "signin-" + UUID.randomUUID();
  private String token;
  private int status;

  @ParameterType("\\d{4}-\\d{2}-\\d{2}")
  public LocalDate isoDate(String date) {
    return LocalDate.parse(date);
  }

  @After
  public void removeTheAccount() {
    customers.findByIdpSubject(subject).ifPresent(customers::delete);
  }

  @Given("a new end user {string} with the email {string}, born on {isoDate}")
  public void aNewEndUser(String name, String email, LocalDate birthDate) {
    token = devTokens.bearer(new EndUserProfile(subject, name, email, birthDate));
  }

  @Given("a new end user whose token has no birth date")
  public void aNewEndUserWithoutBirthDate() {
    token = devTokens.bearerWithoutBirthDate(subject);
  }

  @When("the end user makes the first authenticated request")
  public void theEndUserMakesTheFirstRequest() throws Exception {
    status = statusOf(END_USER_ENDPOINT);
  }

  @Then("the first request is accepted")
  public void theFirstRequestIsAccepted() {
    assertThat(status).isEqualTo(HttpStatus.OK.value());
  }

  @Then("the first request is refused with the status {int}")
  public void theFirstRequestIsRefused(int expected) {
    assertThat(status).isEqualTo(expected);
  }

  @Then(
      "the profile of the end user is stored with the name {string}, the email {string} and the"
          + " birth date {isoDate}")
  public void theProfileIsStored(String name, String email, LocalDate birthDate) {
    Customer account = customers.findByIdpSubject(subject).orElseThrow();
    assertThat(account.name()).isEqualTo(name);
    assertThat(account.email()).isEqualTo(email);
    assertThat(account.birthDate()).isEqualTo(birthDate);
  }

  @Then("no profile is stored for the end user")
  public void noProfileIsStored() {
    assertThat(customers.findByIdpSubject(subject)).isEmpty();
  }

  /** The end-user endpoint accepted the token, and an operator endpoint refuses it. */
  @Then("the account has the role END_USER")
  public void theAccountHasTheRoleEndUser() throws Exception {
    assertThat(status).isEqualTo(HttpStatus.OK.value());
    assertThat(statusOf(OPERATOR_ENDPOINT)).isEqualTo(HttpStatus.FORBIDDEN.value());
  }

  private int statusOf(String url) throws Exception {
    return mockMvc
        .perform(get(url).header(HttpHeaders.AUTHORIZATION, token))
        .andReturn()
        .getResponse()
        .getStatus();
  }
}
