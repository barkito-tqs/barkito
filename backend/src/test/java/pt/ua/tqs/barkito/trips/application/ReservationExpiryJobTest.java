package pt.ua.tqs.barkito.trips.application;

import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ReservationExpiryJobTest {

  @Mock private ReservationService reservations;

  @InjectMocks private ReservationExpiryJob job;

  @Test
  void expiresTheReservationsWhoseHoldIsOver() {
    job.expireDueReservations();

    verify(reservations).expireDue();
  }

  @Test
  void aFailureIsLoggedSoTheNextRunStillHappens() {
    when(reservations.expireDue()).thenThrow(new IllegalStateException("store down"));

    assertThatNoException().isThrownBy(job::expireDueReservations);
  }
}
