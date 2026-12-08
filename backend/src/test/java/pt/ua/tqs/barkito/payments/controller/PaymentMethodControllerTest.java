package pt.ua.tqs.barkito.payments.controller;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static pt.ua.tqs.barkito.accounts.adapter.security.TestRoles.as;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import pt.ua.tqs.barkito.accounts.adapter.security.SecuredWebMvcTestConfig;
import pt.ua.tqs.barkito.accounts.application.CustomerService;
import pt.ua.tqs.barkito.accounts.models.Role;
import pt.ua.tqs.barkito.payments.application.PaymentMethodService;
import pt.ua.tqs.barkito.payments.models.CardSetup;
import pt.ua.tqs.barkito.payments.models.CardSetupRefusedException;
import pt.ua.tqs.barkito.payments.models.CardSummary;
import pt.ua.tqs.barkito.payments.models.SetupMode;

@WebMvcTest(PaymentMethodController.class)
@Import(SecuredWebMvcTestConfig.class)
@Requirement("BRK-54")
class PaymentMethodControllerTest {

  /** The subject that {@code TestRoles.as} puts in the token. */
  private static final String USER = "user";

  private static final String PATH = "/api/v1/payment-method";
  private static final CardSummary CARD = new CardSummary("visa", "4242", 12, 2034);

  @Autowired private MockMvc mockMvc;

  /** Resolves the end user of the token; the controller tests do not reach the database. */
  @MockitoBean private CustomerService customers;

  @MockitoBean private PaymentMethodService paymentMethods;

  @Test
  void startingASetupReturnsTheClientSecretForStripeJs() throws Exception {
    when(paymentMethods.startCardSetup(USER))
        .thenReturn(new CardSetup("seti_1", "seti_1_secret", SetupMode.STRIPE));

    mockMvc
        .perform(post(PATH + "/setup-intent").with(as(Role.END_USER)))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.clientSecret").value("seti_1_secret"))
        .andExpect(jsonPath("$.mode").value("STRIPE"));
  }

  @Test
  void savingAConfirmedSetupReturnsTheCard() throws Exception {
    when(paymentMethods.save(USER, "seti_1")).thenReturn(CARD);

    mockMvc
        .perform(
            put(PATH)
                .with(as(Role.END_USER))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"setupId\":\"seti_1\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.last4").value("4242"));
  }

  @Test
  void aRefusedSetupIs422() throws Exception {
    when(paymentMethods.save(anyString(), anyString()))
        .thenThrow(new CardSetupRefusedException("not succeeded"));

    mockMvc
        .perform(
            put(PATH)
                .with(as(Role.END_USER))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"setupId\":\"seti_x\"}"))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.detail").value("not succeeded"));
  }

  @Test
  void withoutASavedCardTheCardIsNull() throws Exception {
    when(paymentMethods.current(USER)).thenReturn(Optional.empty());

    mockMvc
        .perform(get(PATH).with(as(Role.END_USER)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.card").isEmpty());
  }

  @Test
  void removingTheCardIs204() throws Exception {
    mockMvc.perform(delete(PATH).with(as(Role.END_USER))).andExpect(status().isNoContent());

    verify(paymentMethods).remove(USER);
  }
}
