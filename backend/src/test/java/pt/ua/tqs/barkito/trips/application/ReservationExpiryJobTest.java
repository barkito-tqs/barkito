package pt.ua.tqs.barkito.trips.application;

import static org.assertj.core.api.Assertions.assertThatNoException;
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

@ExtendWith(MockitoExtension.class)
@Requirement("BRK-51")
class ReservationExpiryJobTest {

  private static final UUID FIRST = UUID.randomUUID();
  private static final UUID SECOND = UUID.randomUUID();

  @Mock private ReservationService reservations;

  @InjectMocks private ReservationExpiryJob job;

  @Test
  void expiresEveryReservationWhoseHoldIsOver() {
    when(reservations.dueReservations()).thenReturn(List.of(FIRST, SECOND));

    job.expireDueReservations();

    verify(reservations).expire(FIRST);
    verify(reservations).expire(SECOND);
  }

  @Test
  void oneFailureDoesNotStopTheOthers() {
    when(reservations.dueReservations()).thenReturn(List.of(FIRST, SECOND));
    when(reservations.expire(FIRST)).thenThrow(new IllegalStateException("store down"));

    assertThatNoException().isThrownBy(job::expireDueReservations);
    verify(reservations).expire(SECOND);
  }

  @Test
  void aFailureToFindTheDueReservationsIsLoggedSoTheNextRunStillHappens() {
    when(reservations.dueReservations()).thenThrow(new IllegalStateException("store down"));

    assertThatNoException().isThrownBy(job::expireDueReservations);
  }
}
