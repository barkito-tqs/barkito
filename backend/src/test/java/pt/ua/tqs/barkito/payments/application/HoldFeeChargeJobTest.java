package pt.ua.tqs.barkito.payments.application;

import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pt.ua.tqs.barkito.payments.models.PaymentGatewayException;

@ExtendWith(MockitoExtension.class)
@Requirement("BRK-57")
class HoldFeeChargeJobTest {

  private static final UUID FIRST = UUID.randomUUID();
  private static final UUID SECOND = UUID.randomUUID();

  @Mock private HoldFeeService holdFees;

  @InjectMocks private HoldFeeChargeJob job;

  @Test
  void aGatewayFailureOnOneHoldFeeDoesNotStopTheOthers() {
    when(holdFees.pendingHoldFees()).thenReturn(List.of(FIRST, SECOND));
    doThrow(new PaymentGatewayException("timeout", null)).when(holdFees).charge(FIRST);

    assertThatNoException().isThrownBy(job::chargePendingHoldFees);
    verify(holdFees).charge(SECOND);
  }

  @Test
  void aFailureToFindThePendingHoldFeesIsLoggedSoTheNextRunStillHappens() {
    when(holdFees.pendingHoldFees()).thenThrow(new IllegalStateException("store down"));

    assertThatNoException().isThrownBy(job::chargePendingHoldFees);
  }
}
