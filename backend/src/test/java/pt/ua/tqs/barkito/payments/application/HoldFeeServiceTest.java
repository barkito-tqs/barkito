package pt.ua.tqs.barkito.payments.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static pt.ua.tqs.barkito.payments.models.PaymentStatus.CAPTURED;
import static pt.ua.tqs.barkito.payments.models.PaymentStatus.FAILED;
import static pt.ua.tqs.barkito.payments.models.PaymentStatus.PENDING;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import pt.ua.tqs.barkito.accounts.application.CustomerService;
import pt.ua.tqs.barkito.accounts.models.Customer;
import pt.ua.tqs.barkito.payments.models.ChargeDeclinedException;
import pt.ua.tqs.barkito.payments.models.Payment;
import pt.ua.tqs.barkito.payments.models.PaymentGatewayException;
import pt.ua.tqs.barkito.payments.models.PaymentKind;
import pt.ua.tqs.barkito.payments.port.PaymentGateway;
import pt.ua.tqs.barkito.payments.repository.PaymentRepository;

@Requirement("BRK-57")
class HoldFeeServiceTest {

  private static final Instant NOW = Instant.parse("2026-11-30T10:15:00Z");
  private static final UUID CUSTOMER_ID = UUID.randomUUID();
  private static final UUID RESERVATION = UUID.randomUUID();
  private static final YearMonth CARD_EXPIRY = YearMonth.of(2034, 12);
  private static final int MAX_STANDARD_FEE = 375;

  private final PaymentGateway gateway = mock(PaymentGateway.class);
  private final PaymentRepository payments = mock(PaymentRepository.class);
  private final CustomerService customers = mock(CustomerService.class);
  private final HoldFeeService service =
      new HoldFeeService(customers, gateway, payments, Clock.fixed(NOW, ZoneOffset.UTC));

  private void customerWithCard(String paymentMethodId) {
    Customer customer =
        Customer.restore(
            CUSTOMER_ID,
            "user",
            "Ana",
            "ana@example.com",
            LocalDate.EPOCH,
            Instant.EPOCH,
            "cus_1",
            paymentMethodId,
            paymentMethodId == null ? null : CARD_EXPIRY,
            0);
    when(customers.find(CUSTOMER_ID)).thenReturn(customer);
  }

  private Payment pendingHoldFee() {
    Payment holdFee = Payment.pendingHoldFee(CUSTOMER_ID, RESERVATION, MAX_STANDARD_FEE, NOW);
    when(payments.findLockedById(holdFee.id())).thenReturn(Optional.of(holdFee));
    return holdFee;
  }

  @Test
  void anEndedReservationRecordsItsHoldFeeAsPending() {
    when(customers.find("user"))
        .thenReturn(
            Customer.restore(
                CUSTOMER_ID,
                "user",
                "Ana",
                "ana@example.com",
                LocalDate.EPOCH,
                Instant.EPOCH,
                "cus_1",
                "pm_1",
                CARD_EXPIRY,
                0));

    service.recordPending(RESERVATION, "user", MAX_STANDARD_FEE);

    ArgumentCaptor<Payment> saved = ArgumentCaptor.forClass(Payment.class);
    verify(payments).save(saved.capture());
    assertThat(saved.getValue())
        .extracting(
            Payment::customerId,
            Payment::reservationId,
            Payment::kind,
            Payment::status,
            Payment::amountCents)
        .containsExactly(CUSTOMER_ID, RESERVATION, PaymentKind.HOLD_FEE, PENDING, MAX_STANDARD_FEE);
    verifyNoInteractions(gateway);
  }

  @Test
  void aFeeOfZeroRecordsNothing() {
    service.recordPending(RESERVATION, "user", 0);

    verifyNoInteractions(payments, customers, gateway);
  }

  @Test
  void aChargedHoldFeeIsCapturedWithTheGatewayReference() {
    customerWithCard("pm_1");
    Payment holdFee = pendingHoldFee();
    when(gateway.charge("cus_1", "pm_1", MAX_STANDARD_FEE, "hold-fee-" + RESERVATION))
        .thenReturn("pi_hold");

    service.charge(holdFee.id());

    assertThat(holdFee.status()).isEqualTo(CAPTURED);
    assertThat(holdFee.gatewayReference()).isEqualTo("pi_hold");
    verify(customers, never()).addDebt(any(), anyInt());
  }

  @Test
  void aDeclinedHoldFeeFailsAndBecomesDebt() {
    customerWithCard("pm_1");
    Payment holdFee = pendingHoldFee();
    when(gateway.charge(any(), any(), anyInt(), any()))
        .thenThrow(new ChargeDeclinedException("declined"));

    service.charge(holdFee.id());

    assertThat(holdFee.status()).isEqualTo(FAILED);
    verify(customers).addDebt(CUSTOMER_ID, MAX_STANDARD_FEE);
  }

  @Test
  void aHoldFeeOfAnAccountWithNoCardBecomesDebtWithoutCallingTheGateway() {
    customerWithCard(null);
    Payment holdFee = pendingHoldFee();

    service.charge(holdFee.id());

    assertThat(holdFee.status()).isEqualTo(FAILED);
    verify(customers).addDebt(CUSTOMER_ID, MAX_STANDARD_FEE);
    verifyNoInteractions(gateway);
  }

  @Test
  void aGatewayFailureLeavesTheHoldFeePendingWithNoDebt() {
    customerWithCard("pm_1");
    Payment holdFee = pendingHoldFee();
    when(gateway.charge(any(), any(), anyInt(), any()))
        .thenThrow(new PaymentGatewayException("timeout", null));

    assertThatThrownBy(() -> service.charge(holdFee.id()))
        .isInstanceOf(PaymentGatewayException.class);

    assertThat(holdFee.status()).isEqualTo(PENDING);
    verify(customers, never()).addDebt(any(), anyInt());
  }

  @Test
  void aHoldFeeAlreadySettledIsNotChargedAgain() {
    Payment holdFee = pendingHoldFee();
    holdFee.settle(CAPTURED, "pi_hold");

    service.charge(holdFee.id());

    verifyNoInteractions(gateway, customers);
  }
}
