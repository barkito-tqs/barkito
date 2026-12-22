package pt.ua.tqs.barkito.trips.application;

import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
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

/** BR15: the job that checks the trips whose boat has been stationary too long. */
@ExtendWith(MockitoExtension.class)
@Requirement("BRK-63")
class AbandonedBoatJobTest {

  private static final UUID FIRST = UUID.randomUUID();
  private static final UUID SECOND = UUID.randomUUID();

  @Mock private TripService trips;

  @InjectMocks private AbandonedBoatJob job;

  @Test
  void oneFailureDoesNotStopTheOthers() {
    when(trips.tripsStationaryTooLong()).thenReturn(List.of(FIRST, SECOND));
    doThrow(new IllegalStateException("store down")).when(trips).checkAbandoned(FIRST);

    assertThatNoException().isThrownBy(job::checkDueTrips);
    verify(trips).checkAbandoned(SECOND);
  }

  @Test
  void queryFailureIsLogged() {
    when(trips.tripsStationaryTooLong()).thenThrow(new IllegalStateException("store down"));

    assertThatNoException().isThrownBy(job::checkDueTrips);
    verify(trips, never()).checkAbandoned(any());
  }
}
