package pt.ua.tqs.barkito.accounts.models;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class CustomerTest {

  private static Customer withCardAndDebt(int debtCents) {
    return Customer.restore(UUID.randomUUID(), "sub", "cus_1", "pm_1", debtCents);
  }

  @Test
  void anAccountWithoutAPaymentMethodCannotReserveOrUnlock() {
    Customer customer = Customer.register("sub").linkGatewayCustomer("cus_1");

    assertThatThrownBy(customer::requireCanReserveOrUnlock)
        .isInstanceOf(ReserveOrUnlockRefusedException.class)
        .hasMessageContaining("payment method");
  }

  @Test
  void anAccountWithAPaymentMethodAndNoDebtCanReserveOrUnlock() {
    assertThatCode(withCardAndDebt(Customer.MAX_DEBT_CENTS)::requireCanReserveOrUnlock)
        .doesNotThrowAnyException();
  }

  @Test
  void anAccountWithOneCentOfDebtCannotReserveOrUnlock() {
    assertThatThrownBy(withCardAndDebt(Customer.MAX_DEBT_CENTS + 1)::requireCanReserveOrUnlock)
        .isInstanceOf(ReserveOrUnlockRefusedException.class)
        .hasMessageContaining("debt");
  }

  @Test
  void removingThePaymentMethodRefusesAgain() {
    Customer customer = withCardAndDebt(0).removePaymentMethod();

    assertThatThrownBy(customer::requireCanReserveOrUnlock)
        .isInstanceOf(ReserveOrUnlockRefusedException.class);
  }
}
