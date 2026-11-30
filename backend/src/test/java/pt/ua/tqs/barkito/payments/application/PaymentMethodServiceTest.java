package pt.ua.tqs.barkito.payments.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import pt.ua.tqs.barkito.accounts.application.CustomerService;
import pt.ua.tqs.barkito.accounts.repository.InMemoryCustomerRepository;
import pt.ua.tqs.barkito.payments.models.CardSetupRefusedException;
import pt.ua.tqs.barkito.payments.models.CardSummary;
import pt.ua.tqs.barkito.payments.port.PaymentGateway;

class PaymentMethodServiceTest {

  private static final String USER = "end-user";
  private static final CardSummary CARD = new CardSummary("visa", "4242", 12, 2034);

  private final PaymentGateway gateway = mock(PaymentGateway.class);
  private CustomerService customers;
  private PaymentMethodService service;

  @BeforeEach
  void setUp() {
    customers = new CustomerService(new InMemoryCustomerRepository());
    service = new PaymentMethodService(customers, gateway);
    when(gateway.createCustomer(any())).thenReturn("cus_1");
    when(gateway.describe(anyString())).thenReturn(CARD);
  }

  @Test
  void savingAConfirmedSetupStoresOnlyThePaymentMethodId() {
    service.startCardSetup(USER);
    when(gateway.confirmedPaymentMethod("seti_1", "cus_1")).thenReturn("pm_1");

    CardSummary saved = service.save(USER, "seti_1");

    assertThat(saved).isEqualTo(CARD);
    assertThat(customers.findOrRegister(USER).paymentMethodId()).isEqualTo("pm_1");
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
