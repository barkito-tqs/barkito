package pt.ua.tqs.barkito.payments.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import pt.ua.tqs.barkito.accounts.application.CustomerService;
import pt.ua.tqs.barkito.accounts.repository.InMemoryCustomerRepository;
import pt.ua.tqs.barkito.payments.models.CardSetup;
import pt.ua.tqs.barkito.payments.models.CardSetupRefusedException;
import pt.ua.tqs.barkito.payments.models.CardSummary;
import pt.ua.tqs.barkito.payments.models.PaymentGatewayException;
import pt.ua.tqs.barkito.payments.models.SetupMode;
import pt.ua.tqs.barkito.payments.port.PaymentGateway;

class PaymentMethodServiceTest {

  private static final String USER = "end-user";
  private static final CardSummary CARD = new CardSummary("visa", "4242", 12, 2034);
  private static final CardSetup SETUP = new CardSetup("seti_1", "seti_1_secret", SetupMode.STRIPE);

  private final PaymentGateway gateway = mock(PaymentGateway.class);
  private CustomerService customers;
  private PaymentMethodService service;

  @BeforeEach
  void setUp() {
    customers =
        new CustomerService(
            new InMemoryCustomerRepository(), Clock.fixed(Instant.EPOCH, ZoneOffset.UTC));
    service = new PaymentMethodService(customers, gateway);
    when(gateway.createCustomer(any())).thenReturn("cus_1");
    when(gateway.describe(anyString())).thenReturn(CARD);
    when(gateway.startCardSetup("cus_1")).thenReturn(SETUP);
  }

  private void saveCard(String setupId, String paymentMethodId) {
    when(gateway.confirmedPaymentMethod(setupId, "cus_1")).thenReturn(paymentMethodId);
    service.save(USER, setupId);
  }

  @Test
  void theFirstCardSetupCreatesTheGatewayCustomer() {
    CardSetup setup = service.startCardSetup(USER);

    assertThat(setup).isEqualTo(SETUP);
    assertThat(customers.findOrRegister(USER).gatewayCustomerId()).isEqualTo("cus_1");
    verify(gateway).createCustomer(customers.findOrRegister(USER).id());
  }

  @Test
  void laterCardSetupsReuseTheGatewayCustomer() {
    service.startCardSetup(USER);

    service.startCardSetup(USER);

    verify(gateway, times(1)).createCustomer(any());
    verify(gateway, times(2)).startCardSetup("cus_1");
  }

  @Test
  void aGatewayFailureOnTheFirstSetupLinksNoCustomer() {
    when(gateway.createCustomer(any()))
        .thenThrow(new PaymentGatewayException("down", new RuntimeException()));

    assertThatThrownBy(() -> service.startCardSetup(USER))
        .isInstanceOf(PaymentGatewayException.class);
    assertThat(customers.findOrRegister(USER).gatewayCustomerId()).isNull();
  }

  @Test
  void aGatewayFailureDescribingTheNewCardKeepsTheOldOne() {
    service.startCardSetup(USER);
    saveCard("seti_1", "pm_1");
    when(gateway.confirmedPaymentMethod("seti_2", "cus_1")).thenReturn("pm_2");
    when(gateway.describe("pm_2"))
        .thenThrow(new PaymentGatewayException("down", new RuntimeException()));

    assertThatThrownBy(() -> service.save(USER, "seti_2"))
        .isInstanceOf(PaymentGatewayException.class);
    assertThat(customers.findOrRegister(USER).paymentMethodId()).isEqualTo("pm_1");
  }

  @Test
  void savingBeforeAnySetupIsRefused() {
    assertThatThrownBy(() -> service.save(USER, "seti_1"))
        .isInstanceOf(CardSetupRefusedException.class)
        .hasMessageContaining("Start a card setup");
    verify(gateway, never()).confirmedPaymentMethod(anyString(), anyString());
  }

  @Test
  void savingTheSameCardAgainDetachesNothing() {
    service.startCardSetup(USER);
    saveCard("seti_1", "pm_1");

    saveCard("seti_2", "pm_1");

    verify(gateway, never()).detach(anyString());
  }

  @Test
  void aFailedDetachStillReplacesTheCard() {
    service.startCardSetup(USER);
    saveCard("seti_1", "pm_1");
    doThrow(new PaymentGatewayException("down", new RuntimeException()))
        .when(gateway)
        .detach("pm_1");
    when(gateway.confirmedPaymentMethod("seti_2", "cus_1")).thenReturn("pm_2");

    CardSummary saved = service.save(USER, "seti_2");

    assertThat(saved).isEqualTo(CARD);
    assertThat(customers.findOrRegister(USER).paymentMethodId()).isEqualTo("pm_2");
  }

  @Test
  void theCurrentCardIsDescribedByTheGateway() {
    service.startCardSetup(USER);
    saveCard("seti_1", "pm_1");
    clearInvocations(gateway);

    assertThat(service.current(USER)).contains(CARD);
    verify(gateway).describe("pm_1");
  }

  @Test
  void anAccountWithoutACardHasNoCurrentCard() {
    assertThat(service.current(USER)).isEmpty();
    verify(gateway, never()).describe(anyString());
  }

  @Test
  void removingTheCardDetachesIt() {
    service.startCardSetup(USER);
    saveCard("seti_1", "pm_1");

    service.remove(USER);

    assertThat(customers.findOrRegister(USER).paymentMethodId()).isNull();
    verify(gateway).detach("pm_1");
  }

  @Test
  void removingWithoutACardDoesNothing() {
    service.remove(USER);

    verify(gateway, never()).detach(anyString());
  }

  @Test
  void aFailedDetachStillRemovesTheCard() {
    service.startCardSetup(USER);
    saveCard("seti_1", "pm_1");
    doThrow(new PaymentGatewayException("down", new RuntimeException()))
        .when(gateway)
        .detach("pm_1");

    service.remove(USER);

    assertThat(customers.findOrRegister(USER).paymentMethodId()).isNull();
  }

  @Test
  void savingAConfirmedSetupStoresOnlyThePaymentMethodId() {
    service.startCardSetup(USER);
    when(gateway.confirmedPaymentMethod("seti_1", "cus_1")).thenReturn("pm_1");

    CardSummary saved = service.save(USER, "seti_1");

    assertThat(saved).isEqualTo(CARD);
    assertThat(customers.findOrRegister(USER).paymentMethodId()).isEqualTo("pm_1");
    assertThat(customers.findOrRegister(USER).paymentMethodExpiry()).isEqualTo(CARD.expiry());
    verify(gateway, never()).detach(anyString());
  }

  @Test
  void replacingACardDetachesTheOldOne() {
    service.startCardSetup(USER);
    when(gateway.confirmedPaymentMethod("seti_1", "cus_1")).thenReturn("pm_1");
    when(gateway.confirmedPaymentMethod("seti_2", "cus_1")).thenReturn("pm_2");
    service.save(USER, "seti_1");

    service.save(USER, "seti_2");

    assertThat(customers.findOrRegister(USER).paymentMethodId()).isEqualTo("pm_2");
    verify(gateway).detach("pm_1");
  }

  @Test
  void aRefusedSetupKeepsTheAccountWithoutACard() {
    service.startCardSetup(USER);
    when(gateway.confirmedPaymentMethod("seti_x", "cus_1"))
        .thenThrow(new CardSetupRefusedException("refused"));

    assertThatThrownBy(() -> service.save(USER, "seti_x"))
        .isInstanceOf(CardSetupRefusedException.class);
    assertThat(service.current(USER)).isEmpty();
  }
}
