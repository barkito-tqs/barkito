package pt.ua.tqs.barkito.maintenance.models;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Duration;
import java.util.EnumMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** US-28, BR18: the limits of the SLA deadlines the client manager sets. */
@Requirement("BRK-70")
class SlaDeadlinesTest {

  private static Map<TicketType, Integer> minutes(int tow, int charge) {
    Map<TicketType, Integer> minutes = new EnumMap<>(TicketType.class);
    minutes.put(TicketType.TOW, tow);
    minutes.put(TicketType.CHARGE, charge);
    minutes.put(TicketType.RETURN, 240);
    minutes.put(TicketType.REPAIR, 1440);
    return minutes;
  }

  @Test
  void aDeadlineOfOneMinuteAndATowDeadlineOf31MinutesAreAccepted() {
    SlaDeadlines deadlines = SlaDeadlines.ofMinutes(minutes(31, 1));

    assertThat(deadlines.deadline(TicketType.TOW)).isEqualTo(Duration.ofMinutes(31));
    assertThat(deadlines.deadline(TicketType.CHARGE)).isEqualTo(Duration.ofMinutes(1));
  }

  @Test
  void aDeadlineOfZeroMinutesIsRefused() {
    assertThatThrownBy(() -> SlaDeadlines.ofMinutes(minutes(120, 0)))
        .isInstanceOf(InvalidSlaDeadlinesException.class);
  }

  @Test
  void aTowDeadlineOf30MinutesIsRefused() {
    assertThatThrownBy(() -> SlaDeadlines.ofMinutes(minutes(30, 120)))
        .isInstanceOf(InvalidSlaDeadlinesException.class)
        .hasMessageContaining("TOW");
  }

  @Test
  void everyTicketTypeNeedsADeadline() {
    Map<TicketType, Integer> minutes = minutes(120, 120);
    minutes.remove(TicketType.REPAIR);

    assertThatThrownBy(() -> SlaDeadlines.ofMinutes(minutes))
        .isInstanceOf(InvalidSlaDeadlinesException.class)
        .hasMessageContaining("REPAIR");
  }

  @Test
  void onlyTowingKeepsItsOnSiteDeadlineWithTheNewClosingDeadline() {
    SlaDeadlines deadlines = SlaDeadlines.ofMinutes(minutes(180, 60));

    assertThat(deadlines.policyFor(TicketType.TOW))
        .isEqualTo(
            new SlaPolicy(TicketType.TOW, Duration.ofMinutes(180), SlaPolicy.TOW_ON_SITE, true));
    assertThat(deadlines.policyFor(TicketType.CHARGE))
        .isEqualTo(new SlaPolicy(TicketType.CHARGE, Duration.ofMinutes(60), null, false));
  }
}
