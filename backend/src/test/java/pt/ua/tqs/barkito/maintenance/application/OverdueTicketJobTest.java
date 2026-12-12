package pt.ua.tqs.barkito.maintenance.application;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
@Requirement("BRK-67")
class OverdueTicketJobTest {

  @Mock private TicketService tickets;

  /** A failure to find the SLA breaches does not delay the on-site alerts of the towing tickets. */
  @Test
  void theOnSiteTargetsAreCheckedEvenWhenTheSlaCheckFails() {
    UUID tow = UUID.randomUUID();
    when(tickets.breachedTickets()).thenThrow(new IllegalStateException("database down"));
    when(tickets.missedOnSiteTargets()).thenReturn(List.of(tow));

    new OverdueTicketJob(tickets).markOverdueTickets();

    verify(tickets).markOnSiteOverdue(tow);
  }
}
