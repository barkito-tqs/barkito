package pt.ua.tqs.barkito.accounts.models;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.UUID;
import org.junit.jupiter.api.Test;

@Requirement("BRK-54")
class CustomerTest {

  private static final YearMonth NOW = YearMonth.of(2026, 11);
  private static final LocalDate BIRTH_DATE = LocalDate.of(2001, 3, 4);
  private static final Instant CREATED_AT = Instant.parse("2026-11-05T10:15:30Z");

  private static Customer registered() {
    return Customer.register("sub", "Ana Silva", "ana@example.com", BIRTH_DATE, CREATED_AT);
  }

  private static Customer withCard(YearMonth expiry, int debtCents) {
    return Customer.restore(
        UUID.randomUUID(),
        "sub",
        "Ana Silva",
        "ana@example.com",
        BIRTH_DATE,
        CREATED_AT,
        "cus_1",
        "pm_1",
        expiry,
        debtCents);
  }

  private static Customer withCardAndDebt(int debtCents) {
    return withCard(NOW.plusYears(1), debtCents);
  }

  @Test
  @Requirement("BRK-47")
  void aNewAccountKeepsTheProfileItWasRegisteredWith() {
    Customer customer = registered();

    assertThat(customer.idpSubject()).isEqualTo("sub");
    assertThat(customer.name()).isEqualTo("Ana Silva");
    assertThat(customer.email()).isEqualTo("ana@example.com");
    assertThat(customer.birthDate()).isEqualTo(LocalDate.of(2001, 3, 4));
    assertThat(customer.createdAt()).isEqualTo(Instant.parse("2026-11-05T10:15:30Z"));
  }

  @Test
  @Requirement("BRK-47")
  void aProfileNeedsAllItsFields() {
    assertThatThrownBy(() -> Customer.register("sub", null, "a@b.c", BIRTH_DATE, CREATED_AT))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> Customer.register("sub", "Ana", null, BIRTH_DATE, CREATED_AT))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> Customer.register("sub", "Ana", "a@b.c", null, CREATED_AT))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> Customer.register("sub", "Ana", "a@b.c", BIRTH_DATE, null))
        .isInstanceOf(NullPointerException.class);
  }

  @Test
  void anAccountWithoutAPaymentMethodCannotReserveOrUnlock() {
    Customer customer = registered();
    customer.linkGatewayCustomer("cus_1");

    assertThatThrownBy(() -> customer.requireCanReserveOrUnlock(NOW))
        .isInstanceOf(ReserveOrUnlockRefusedException.class)
        .hasMessageContaining("payment method");
  }

  @Test
  void anAccountWithAPaymentMethodAndNoDebtCanReserveOrUnlock() {
    assertThatCode(() -> withCardAndDebt(Customer.MAX_DEBT_CENTS).requireCanReserveOrUnlock(NOW))
        .doesNotThrowAnyException();
  }

  @Test
  void anAccountWithOneCentOfDebtCannotReserveOrUnlock() {
    assertThatThrownBy(
            () -> withCardAndDebt(Customer.MAX_DEBT_CENTS + 1).requireCanReserveOrUnlock(NOW))
        .isInstanceOf(ReserveOrUnlockRefusedException.class)
        .hasMessageContaining("debt");
  }

  @Test
  void aCardThatExpiresThisMonthIsStillValid() {
    assertThatCode(() -> withCard(NOW, 0).requireCanReserveOrUnlock(NOW))
        .doesNotThrowAnyException();
  }

  @Test
  void aCardThatExpiredLastMonthCannotReserveOrUnlock() {
    assertThatThrownBy(() -> withCard(NOW.minusMonths(1), 0).requireCanReserveOrUnlock(NOW))
        .isInstanceOf(ReserveOrUnlockRefusedException.class)
        .hasMessageContaining("expired");
  }

  @Test
  void removingThePaymentMethodRefusesAgain() {
    Customer customer = withCardAndDebt(0);
    customer.removePaymentMethod();

    assertThatThrownBy(() -> customer.requireCanReserveOrUnlock(NOW))
        .isInstanceOf(ReserveOrUnlockRefusedException.class);
  }

  @Test
  void aPaymentMethodNeedsItsExpiry() {
    UUID id = UUID.randomUUID();

    assertThatThrownBy(
            () ->
                Customer.restore(
                    id,
                    "sub",
                    "Ana Silva",
                    "ana@example.com",
                    BIRTH_DATE,
                    CREATED_AT,
                    "cus_1",
                    "pm_1",
                    null,
                    0))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void addingDebtBlocksReservingOrUnlocking() {
    Customer customer = withCardAndDebt(0);

    customer.addDebt(1);

    assertThat(customer.debtCents()).isEqualTo(1);
    assertThatThrownBy(() -> customer.requireCanReserveOrUnlock(NOW))
        .isInstanceOf(ReserveOrUnlockRefusedException.class);
  }

  @Test
  void negativeDebtIsRefused() {
    Customer customer = withCardAndDebt(0);

    assertThatThrownBy(() -> customer.addDebt(-1)).isInstanceOf(IllegalArgumentException.class);
  }
}
