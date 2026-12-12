package pt.ua.tqs.barkito.payments.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static pt.ua.tqs.barkito.payments.models.PaymentKind.CAPTURE;
import static pt.ua.tqs.barkito.payments.models.PaymentKind.CHARGE;
import static pt.ua.tqs.barkito.payments.models.PaymentKind.DEPOSIT;
import static pt.ua.tqs.barkito.payments.models.PaymentKind.RELEASE;
import static pt.ua.tqs.barkito.payments.models.PaymentStatus.AUTHORISED;
import static pt.ua.tqs.barkito.payments.models.PaymentStatus.CAPTURED;
import static pt.ua.tqs.barkito.payments.models.PaymentStatus.FAILED;
import static pt.ua.tqs.barkito.payments.models.PaymentStatus.PENDING;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import pt.ua.tqs.barkito.accounts.application.CustomerService;
import pt.ua.tqs.barkito.accounts.models.Customer;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.payments.models.ChargeDeclinedException;
import pt.ua.tqs.barkito.payments.models.DepositDeclinedException;
import pt.ua.tqs.barkito.payments.models.Payment;
import pt.ua.tqs.barkito.payments.models.PaymentGatewayException;
import pt.ua.tqs.barkito.payments.models.PaymentKind;
import pt.ua.tqs.barkito.payments.models.PaymentStatus;
import pt.ua.tqs.barkito.payments.port.PaymentGateway;
import pt.ua.tqs.barkito.payments.repository.PaymentRepository;

@Requirement("BRK-55")
class DepositServiceTest {

  private static final Instant NOW = Instant.parse("2026-11-30T10:00:00Z");
  private static final UUID CUSTOMER_ID = UUID.randomUUID();
  private static final UUID TRIP = UUID.randomUUID();
  private static final int STANDARD_DEPOSIT = 3000;

  private final PaymentGateway gateway = mock(PaymentGateway.class);
  private final PaymentRepository payments = mock(PaymentRepository.class);
  private final CustomerService customers = mock(CustomerService.class);
  private final List<Payment> saved = new ArrayList<>();
  private final DepositService service =
      new DepositService(customers, gateway, payments, Clock.fixed(NOW, ZoneOffset.UTC));

  @BeforeEach
  void setUp() {
    Customer customer =
        Customer.restore(
            CUSTOMER_ID,
            "user",
            "Ana",
            "ana@example.com",
            LocalDate.EPOCH,
            Instant.EPOCH,
            "cus_1",
            "pm_1",
            YearMonth.of(2034, 12),
            0);
    lenient().when(customers.find("user")).thenReturn(customer);
    lenient().when(customers.find(CUSTOMER_ID)).thenReturn(customer);
    lenient()
        .when(payments.save(any(Payment.class)))
        .thenAnswer(
            invocation -> {
              Payment payment = invocation.getArgument(0);
              saved.add(payment);
              return payment;
            });
  }

  private void depositOf(int cents) {
    when(payments.findLockedByTripIdAndKind(TRIP, DEPOSIT))
        .thenReturn(
            Optional.of(
                Payment.record(CUSTOMER_ID, TRIP, DEPOSIT, AUTHORISED, cents, "pi_dep", NOW)));
  }

  private Optional<Payment> rowOf(PaymentKind kind) {
    return saved.stream().filter(payment -> payment.kind() == kind).findFirst();
  }

  private int amountOf(PaymentKind kind) {
    return rowOf(kind).map(Payment::amountCents).orElse(0);
  }

  private PaymentStatus statusOf(PaymentKind kind) {
    return rowOf(kind).orElseThrow().status();
  }

  @ParameterizedTest
  @CsvSource({"STANDARD, 3000", "XL, 6000"})
  void holdAuthorisesTheDepositOfTheBoatType(BoatType type, int cents) {
    when(gateway.authoriseDeposit("cus_1", "pm_1", cents, "deposit-" + TRIP + "-pm_1"))
        .thenReturn("pi_dep");

    service.hold("user", TRIP, type);

    assertThat(saved)
        .singleElement()
        .extracting(Payment::kind, Payment::status, Payment::amountCents, Payment::gatewayReference)
        .containsExactly(DEPOSIT, AUTHORISED, cents, "pi_dep");
  }

  @Test
  void aDeclinedDepositIsRefusedAndNothingIsRecorded() {
    when(gateway.authoriseDeposit(any(), any(), anyInt(), any()))
        .thenThrow(new DepositDeclinedException("declined"));

    assertThatThrownBy(() -> service.hold("user", TRIP, BoatType.STANDARD))
        .isInstanceOf(DepositDeclinedException.class);
    assertThat(saved).isEmpty();
  }

  @Test
  void aSecondHoldForTheSameTripIsRefusedBeforeTheGateway() {
    when(payments.findByTripIdAndKind(TRIP, DEPOSIT))
        .thenReturn(
            Optional.of(
                Payment.record(CUSTOMER_ID, TRIP, DEPOSIT, AUTHORISED, 3000, "pi_dep", NOW)));

    assertThatThrownBy(() -> service.hold("user", TRIP, BoatType.STANDARD))
        .isInstanceOf(IllegalStateException.class);
    verify(gateway, never()).authoriseDeposit(any(), any(), anyInt(), any());
  }

  @ParameterizedTest
  @CsvSource({"2999, 1", "3000, 0"})
  void settlingWithinTheDepositCapturesTheDueAndReleasesTheRest(int due, int released) {
    depositOf(STANDARD_DEPOSIT);

    service.settle(TRIP, due);

    verify(gateway).capture("pi_dep", due, "capture-" + TRIP);
    verify(gateway, never()).charge(any(), any(), anyInt(), any());
    assertThat(amountOf(CAPTURE)).isEqualTo(due);
    assertThat(amountOf(RELEASE)).isEqualTo(released);
    verify(customers, never()).addDebt(any(), anyInt());
  }

  @Test
  void theExcessAboveTheDepositIsChargedAtOnce() {
    depositOf(STANDARD_DEPOSIT);
    when(gateway.charge("cus_1", "pm_1", 1, "charge-" + TRIP)).thenReturn("pi_chg");

    service.settle(TRIP, STANDARD_DEPOSIT + 1);

    verify(gateway).capture("pi_dep", STANDARD_DEPOSIT, "capture-" + TRIP);
    assertThat(amountOf(CHARGE)).isEqualTo(1);
    verify(customers, never()).addDebt(any(), anyInt());
  }

  @Test
  void anExcessThatCannotBeChargedBecomesDebt() {
    depositOf(STANDARD_DEPOSIT);
    when(gateway.charge(any(), any(), anyInt(), any()))
        .thenThrow(new ChargeDeclinedException("declined"));

    service.settle(TRIP, STANDARD_DEPOSIT + 1);

    verify(customers).addDebt(CUSTOMER_ID, 1);
    assertThat(statusOf(CHARGE)).isEqualTo(FAILED);
  }

  @Test
  void aChargeThatFailsWithoutADeclineIsRethrownAndBecomesNoDebt() {
    depositOf(STANDARD_DEPOSIT);
    when(gateway.charge(any(), any(), anyInt(), any()))
        .thenThrow(new PaymentGatewayException("timeout", null));

    assertThatThrownBy(() -> service.settle(TRIP, STANDARD_DEPOSIT + 1))
        .isInstanceOf(PaymentGatewayException.class);
    verify(customers, never()).addDebt(any(), anyInt());
    assertThat(rowOf(CHARGE)).isEmpty();
  }

  @Test
  void aCaptureThatFailsAfterTheCommitKeepsAPendingCapture() {
    depositOf(STANDARD_DEPOSIT);
    doThrow(new PaymentGatewayException("gateway down", new RuntimeException()))
        .when(gateway)
        .capture("pi_dep", 750, "capture-" + TRIP);

    assertThat(service.settleAfterCommit(TRIP, 750)).isFalse();

    assertThat(rowOf(CAPTURE))
        .hasValueSatisfying(
            payment -> {
              assertThat(payment.status()).isEqualTo(PENDING);
              assertThat(payment.amountCents()).isEqualTo(750);
              assertThat(payment.gatewayReference()).isEqualTo("pi_dep");
            });
  }

  @Test
  void aTripThatWasAlreadySettledIsNotRecordedAgain() {
    depositOf(STANDARD_DEPOSIT);
    when(payments.existsByTripIdAndKindIn(eq(TRIP), any())).thenReturn(true);

    assertThatThrownBy(() -> service.settleAfterCommit(TRIP, 750))
        .isInstanceOf(IllegalStateException.class);

    assertThat(saved).noneMatch(payment -> payment.status() == PENDING);
  }

  @Test
  void aChargeThatFailsAfterTheCaptureKeepsTheExcessPending() {
    depositOf(500);
    // The guard finds no settlement; the capture is recorded before the charge fails, so the next
    // look sees it, and the excess over the deposit has no charge yet.
    when(payments.existsByTripIdAndKindIn(eq(TRIP), any())).thenReturn(false, true, false);
    doThrow(new PaymentGatewayException("gateway down", new RuntimeException()))
        .when(gateway)
        .charge(anyString(), anyString(), anyInt(), anyString());

    assertThat(service.settleAfterCommit(TRIP, 900)).isFalse();

    assertThat(rowOf(CHARGE))
        .hasValueSatisfying(
            payment -> {
              assertThat(payment.status()).isEqualTo(PENDING);
              assertThat(payment.amountCents()).isEqualTo(400);
            });
    // The capture went through; only the excess over the deposit is left to charge.
    assertThat(saved).anyMatch(payment -> payment.kind() == CAPTURE);
  }

  @Test
  void nothingIsRecordedWhenNothingIsDue() {
    depositOf(STANDARD_DEPOSIT);
    doThrow(new PaymentGatewayException("gateway down", new RuntimeException()))
        .when(gateway)
        .cancelAuthorisation("pi_dep", "cancel-" + TRIP);

    assertThat(service.settleAfterCommit(TRIP, 0)).isFalse();

    assertThat(saved).noneMatch(payment -> payment.status() == PENDING);
  }

  @Test
  void aPendingCaptureIsSettledInPlaceWhenTheSettlementIsRetried() {
    depositOf(STANDARD_DEPOSIT);
    Payment pending = Payment.record(CUSTOMER_ID, TRIP, CAPTURE, PENDING, 750, "pi_dep", NOW);
    when(payments.findLockedByTripIdAndKindAndStatus(TRIP, CAPTURE, PENDING))
        .thenReturn(Optional.of(pending));

    service.settle(TRIP, 750);

    assertThat(pending.status()).isEqualTo(CAPTURED);
    assertThat(pending.gatewayReference()).isEqualTo("pi_dep");
    verify(payments).save(pending);
    assertThat(saved)
        .filteredOn(payment -> payment != pending)
        .extracting(Payment::kind)
        .doesNotContain(CAPTURE);
  }

  @Test
  void aPendingChargeIsTakenWhenTheSettlementIsRetried() {
    depositOf(500);
    Payment pending = Payment.record(CUSTOMER_ID, TRIP, CHARGE, PENDING, 400, null, NOW);
    when(payments.findLockedByTripIdAndKindAndStatus(TRIP, CHARGE, PENDING))
        .thenReturn(Optional.of(pending));
    when(gateway.charge("cus_1", "pm_1", 400, "charge-" + TRIP)).thenReturn("ch_1");

    service.settle(TRIP, 900);

    assertThat(pending.status()).isEqualTo(CAPTURED);
    assertThat(pending.gatewayReference()).isEqualTo("ch_1");
    verify(payments).save(pending);
    assertThat(saved).noneMatch(payment -> payment.kind() == CAPTURE);
  }

  @Test
  void aPendingChargeThatTheCardDeclinesBecomesDebt() {
    depositOf(500);
    Payment pending = Payment.record(CUSTOMER_ID, TRIP, CHARGE, PENDING, 400, null, NOW);
    when(payments.findLockedByTripIdAndKindAndStatus(TRIP, CHARGE, PENDING))
        .thenReturn(Optional.of(pending));
    when(gateway.charge("cus_1", "pm_1", 400, "charge-" + TRIP))
        .thenThrow(new ChargeDeclinedException("declined"));

    service.settle(TRIP, 900);

    assertThat(pending.status()).isEqualTo(FAILED);
    verify(customers).addDebt(CUSTOMER_ID, 400);
  }

  @Test
  void aSettlementAfterTheCommitThatWorksRecordsTheCapture() {
    depositOf(STANDARD_DEPOSIT);

    assertThat(service.settleAfterCommit(TRIP, 750)).isTrue();

    assertThat(statusOf(CAPTURE)).isEqualTo(CAPTURED);
  }

  @Test
  void nothingDueCancelsTheAuthorisation() {
    depositOf(STANDARD_DEPOSIT);

    service.settle(TRIP, 0);

    verify(gateway).cancelAuthorisation("pi_dep", "cancel-" + TRIP);
    verify(gateway, never()).capture(any(), anyInt(), any());
    assertThat(amountOf(RELEASE)).isEqualTo(STANDARD_DEPOSIT);
  }

  @Test
  void aFailedCaptureIsRethrownAndNothingIsRecordedOrCharged() {
    depositOf(STANDARD_DEPOSIT);
    doThrow(new PaymentGatewayException("timeout", null))
        .when(gateway)
        .capture(any(), anyInt(), any());

    assertThatThrownBy(() -> service.settle(TRIP, STANDARD_DEPOSIT + 1))
        .isInstanceOf(PaymentGatewayException.class);
    assertThat(saved).isEmpty();
    verify(gateway, never()).cancelAuthorisation(any(), any());
    verify(gateway, never()).charge(any(), any(), anyInt(), any());
  }

  @Test
  void aFailedReleaseIsRethrownAndNothingIsRecorded() {
    depositOf(STANDARD_DEPOSIT);
    doThrow(new PaymentGatewayException("timeout", null))
        .when(gateway)
        .cancelAuthorisation(any(), any());

    assertThatThrownBy(() -> service.settle(TRIP, 0)).isInstanceOf(PaymentGatewayException.class);
    assertThat(saved).isEmpty();
  }

  @Test
  void anExcessWithNoSavedCardBecomesDebtWithoutCallingTheGateway() {
    depositOf(STANDARD_DEPOSIT);
    when(customers.find(CUSTOMER_ID))
        .thenReturn(
            Customer.restore(
                CUSTOMER_ID,
                "user",
                "Ana",
                "ana@example.com",
                LocalDate.EPOCH,
                Instant.EPOCH,
                "cus_1",
                null,
                null,
                0));

    service.settle(TRIP, STANDARD_DEPOSIT + 1);

    verify(gateway, never()).charge(any(), any(), anyInt(), any());
    verify(customers).addDebt(CUSTOMER_ID, 1);
    assertThat(statusOf(CHARGE)).isEqualTo(FAILED);
  }

  @Test
  void aTripIsSettledOnlyOnce() {
    depositOf(STANDARD_DEPOSIT);
    when(payments.existsByTripIdAndKindIn(eq(TRIP), any())).thenReturn(true);

    assertThatThrownBy(() -> service.settle(TRIP, 100)).isInstanceOf(IllegalStateException.class);
    verify(gateway, never()).capture(any(), anyInt(), any());
  }
}
