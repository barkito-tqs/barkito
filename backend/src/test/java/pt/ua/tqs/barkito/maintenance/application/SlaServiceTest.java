package pt.ua.tqs.barkito.maintenance.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import pt.ua.tqs.barkito.maintenance.models.SlaDeadline;
import pt.ua.tqs.barkito.maintenance.models.SlaDeadlines;
import pt.ua.tqs.barkito.maintenance.models.SlaPolicy;
import pt.ua.tqs.barkito.maintenance.models.TicketType;
import pt.ua.tqs.barkito.maintenance.repository.SlaDeadlineRepository;

/** US-28: the SLA deadlines the client manager sets, read and replaced in the database. */
@Requirement("BRK-70")
class SlaServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

  private final SlaDeadlineRepository repository = mock(SlaDeadlineRepository.class);
  private final SlaService service =
      new SlaService(repository, Clock.fixed(NOW, ZoneId.of("Europe/Lisbon")));

  private static SlaDeadline stored(TicketType type, Duration deadline) {
    SlaDeadline row = mock(SlaDeadline.class);
    when(row.ticketType()).thenReturn(type);
    when(row.deadline()).thenReturn(deadline);
    return row;
  }

  @Test
  void changingReplacesEveryDeadlineAndReturnsThoseInForce() {
    SlaDeadline repair = stored(TicketType.REPAIR, Duration.ofHours(24));
    SlaDeadline tow = stored(TicketType.TOW, Duration.ofHours(2));
    when(repository.findAll()).thenReturn(List.of(repair, tow));
    SlaDeadlines changed =
        SlaDeadlines.ofMinutes(
            Map.of(
                TicketType.TOW,
                90,
                TicketType.CHARGE,
                60,
                TicketType.RETURN,
                240,
                TicketType.REPAIR,
                180));

    SlaDeadlines inForce = service.change(changed);

    verify(repair).change(Duration.ofMinutes(180), NOW);
    verify(tow).change(Duration.ofMinutes(90), NOW);
    assertThat(inForce.deadline(TicketType.REPAIR)).isEqualTo(Duration.ofHours(24));
  }

  @Test
  void aNewTicketTakesThePolicyOfTheStoredDeadline() {
    SlaDeadline repair = stored(TicketType.REPAIR, Duration.ofHours(3));
    when(repository.findById(TicketType.REPAIR)).thenReturn(Optional.of(repair));

    assertThat(service.policyFor(TicketType.REPAIR))
        .isEqualTo(SlaPolicy.of(TicketType.REPAIR, Duration.ofHours(3)));
  }

  @Test
  void aTicketTypeWithoutAStoredDeadlineIsAnError() {
    when(repository.findById(TicketType.TOW)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.policyFor(TicketType.TOW))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("TOW");
  }
}
