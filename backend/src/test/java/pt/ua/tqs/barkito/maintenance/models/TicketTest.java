package pt.ua.tqs.barkito.maintenance.models;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import pt.ua.tqs.barkito.fleet.models.ProblemCategory;
import pt.ua.tqs.barkito.rules.models.OperatingHours;

@Requirement("BRK-58")
class TicketTest {

  private static final ZoneId ZONE = ZoneId.of("Europe/Lisbon");
  private static final Instant TEN_AM = Instant.parse("2026-11-26T10:00:00Z");

  @Test
  void aNewTicketIsOpenWithTheDeadlinesOfItsPolicy() {
    UUID boat = UUID.randomUUID();
    UUID technician = UUID.randomUUID();

    Ticket ticket =
        Ticket.open(
            boat,
            TicketType.TOW,
            technician,
            TEN_AM,
            SlaPolicy.DEFAULTS.get(TicketType.TOW),
            OperatingHours.DEFAULT,
            ZONE);

    assertThat(ticket.isOpen()).isTrue();
    assertThat(ticket.boatId()).isEqualTo(boat);
    assertThat(ticket.technicianId()).isEqualTo(technician);
    assertThat(ticket.openedAt()).isEqualTo(TEN_AM);
    assertThat(ticket.dueAt()).isEqualTo(Instant.parse("2026-11-26T12:00:00Z"));
    assertThat(ticket.onSiteDueAt()).isEqualTo(Instant.parse("2026-11-26T10:30:00Z"));
  }

  @Test
  void assigningATicketKeepsItsDeadlines() {
    Ticket unassigned =
        Ticket.open(
            UUID.randomUUID(),
            TicketType.REPAIR,
            null,
            TEN_AM,
            SlaPolicy.DEFAULTS.get(TicketType.REPAIR),
            OperatingHours.DEFAULT,
            ZONE);
    UUID technician = UUID.randomUUID();
    Ticket before =
        new Ticket(
            unassigned.id(),
            unassigned.boatId(),
            unassigned.type(),
            unassigned.status(),
            null,
            unassigned.openedAt(),
            unassigned.dueAt(),
            unassigned.onSiteDueAt(),
            unassigned.closedAt());

    unassigned.assignTo(technician);

    assertThat(unassigned.technicianId()).isEqualTo(technician);
    assertThat(unassigned)
        .usingRecursiveComparison()
        .ignoringFields("technicianId")
        .isEqualTo(before);
  }

  @Test
  void aTicketWithoutOnSiteDeadlineHasNone() {
    Ticket ticket =
        Ticket.open(
            UUID.randomUUID(),
            TicketType.CHARGE,
            null,
            TEN_AM,
            SlaPolicy.DEFAULTS.get(TicketType.CHARGE),
            OperatingHours.DEFAULT,
            ZONE);

    assertThat(ticket.onSiteDueAt()).isNull();
    assertThat(ticket.technicianId()).isNull();
  }

  @Test
  @Requirement("BRK-59")
  void closingATicketRecordsTheClosingTime() {
    Ticket ticket =
        Ticket.open(
            UUID.randomUUID(),
            TicketType.CHARGE,
            UUID.randomUUID(),
            TEN_AM,
            SlaPolicy.DEFAULTS.get(TicketType.CHARGE),
            OperatingHours.DEFAULT,
            ZONE);
    Instant closingTime = TEN_AM.plusSeconds(40 * 60);

    ticket.close(closingTime);

    assertThat(ticket.status()).isEqualTo(TicketStatus.CLOSED);
    assertThat(ticket.isOpen()).isFalse();
    assertThat(ticket.closedAt()).isEqualTo(closingTime);
  }

  @Test
  @Requirement("BRK-59")
  void aClosedTicketCannotBeClosedAgain() {
    Ticket closed =
        Ticket.open(
            UUID.randomUUID(),
            TicketType.CHARGE,
            UUID.randomUUID(),
            TEN_AM,
            SlaPolicy.DEFAULTS.get(TicketType.CHARGE),
            OperatingHours.DEFAULT,
            ZONE);
    closed.close(TEN_AM);

    assertThatThrownBy(() -> closed.close(TEN_AM)).isInstanceOf(TicketActionRefusedException.class);
  }

  @Test
  @Requirement("BRK-66")
  void aTicketClosedAtItsDeadlineMeetsTheSlaAndOneSecondLaterIsOverdue() {
    Instant deadline = Instant.parse("2026-11-26T12:00:00Z");
    Ticket onTime = charge();
    Ticket late = charge();

    onTime.close(deadline);
    late.close(deadline.plusSeconds(1));

    assertThat(onTime.isOverdue()).isFalse();
    assertThat(late.isOverdue()).isTrue();
    assertThat(late.overdueAt()).isEqualTo(deadline.plusSeconds(1));
  }

  @Test
  @Requirement("BRK-66")
  void anOpenTicketIsMarkedOverdueOnlyOnceAfterItsDeadline() {
    Ticket ticket = charge();
    Instant deadline = ticket.dueAt();

    assertThat(ticket.markOverdueAt(deadline)).isFalse();
    assertThat(ticket.markOverdueAt(deadline.plusSeconds(1))).isTrue();
    assertThat(ticket.markOverdueAt(deadline.plusSeconds(2))).isFalse();
    assertThat(ticket.overdueAt()).isEqualTo(deadline.plusSeconds(1));
  }

  /** A CHARGE ticket opened at 10:00 UTC, within the operating hours, so due at 12:00 (BR18). */
  private static Ticket charge() {
    return Ticket.open(
        UUID.randomUUID(),
        TicketType.CHARGE,
        UUID.randomUUID(),
        TEN_AM,
        SlaPolicy.DEFAULTS.get(TicketType.CHARGE),
        OperatingHours.DEFAULT,
        ZONE);
  }

  @Test
  @Requirement("BRK-60")
  void aClosedTicketCannotBeReassigned() {
    Ticket closed = charge();
    closed.close(TEN_AM);

    assertThatThrownBy(() -> closed.reassignTo(UUID.randomUUID()))
        .isInstanceOf(TicketActionRefusedException.class);
  }

  // --- US-38: the problem the end user reported ---

  private static Ticket aRepairTicket() {
    return Ticket.open(
        UUID.randomUUID(),
        TicketType.REPAIR,
        null,
        TEN_AM,
        SlaPolicy.DEFAULTS.get(TicketType.REPAIR),
        OperatingHours.DEFAULT,
        ZONE);
  }

  @Requirement("BRK-61")
  @Test
  void aNewTicketHasNoReportedProblem() {
    assertThat(aRepairTicket().reportedProblem()).isEmpty();
  }

  @Requirement("BRK-61")
  @Test
  void aReportedProblemIsKept() {
    Ticket ticket = aRepairTicket();

    ticket.reportProblem(ProblemCategory.ENGINE, "Noisy when it speeds up");

    assertThat(ticket.reportedProblem())
        .contains(new ReportedProblem(ProblemCategory.ENGINE, "Noisy when it speeds up"));
  }

  @Requirement("BRK-61")
  @ParameterizedTest
  @NullSource
  @ValueSource(strings = {"", "   "})
  void aBlankNoteIsNoNote(String note) {
    Ticket ticket = aRepairTicket();

    ticket.reportProblem(ProblemCategory.HULL, note);

    assertThat(ticket.reportedProblem()).contains(new ReportedProblem(ProblemCategory.HULL, null));
  }

  @Requirement("BRK-61")
  @Test
  void aLaterReportReplacesTheEarlierOne() {
    Ticket ticket = aRepairTicket();
    ticket.reportProblem(ProblemCategory.ENGINE, "Noisy");

    ticket.reportProblem(ProblemCategory.BATTERY, "Drains fast");

    assertThat(ticket.reportedProblem())
        .contains(new ReportedProblem(ProblemCategory.BATTERY, "Drains fast"));
  }

  private static Ticket towOpenedAtTenAm() {
    return Ticket.open(
        UUID.randomUUID(),
        TicketType.TOW,
        UUID.randomUUID(),
        TEN_AM,
        SlaPolicy.DEFAULTS.get(TicketType.TOW),
        OperatingHours.DEFAULT,
        ZONE);
  }

  /** BR18: on site at 30:00 meets the target; at 30:01 it is breached. */
  @Test
  @Requirement("BRK-67")
  void arrivingAtThirtyMinutesMeetsTheOnSiteTargetAndOneSecondLaterBreachesIt() {
    Ticket onTime = towOpenedAtTenAm();
    Ticket late = towOpenedAtTenAm();
    Instant thirtyMinutes = Instant.parse("2026-11-26T10:30:00Z");
    Instant oneSecondLater = Instant.parse("2026-11-26T10:30:01Z");

    assertThat(onTime.recordArrival(thirtyMinutes)).isFalse();
    assertThat(late.recordArrival(oneSecondLater)).isTrue();

    assertThat(onTime.arrivedAt()).isEqualTo(thirtyMinutes);
    assertThat(onTime.onSiteOverdueAt()).isNull();
    assertThat(late.onSiteOverdueAt()).isEqualTo(oneSecondLater);
  }

  /** A missed on-site target is marked once, so the operator is alerted once. */
  @Test
  @Requirement("BRK-67")
  void aMissedOnSiteTargetIsMarkedOnce() {
    Ticket ticket = towOpenedAtTenAm();
    Instant missed = Instant.parse("2026-11-26T10:31:00Z");

    assertThat(ticket.markOnSiteOverdueAt(Instant.parse("2026-11-26T10:30:00Z"))).isFalse();
    assertThat(ticket.markOnSiteOverdueAt(missed)).isTrue();
    assertThat(ticket.markOnSiteOverdueAt(Instant.parse("2026-11-26T10:35:00Z"))).isFalse();
    assertThat(ticket.recordArrival(Instant.parse("2026-11-26T10:40:00Z"))).isFalse();

    assertThat(ticket.onSiteOverdueAt()).isEqualTo(missed);
    assertThat(ticket.hasArrived()).isTrue();
  }

  @Test
  @Requirement("BRK-67")
  void onlyAnOpenTowTicketRecordsTheArrivalOnSiteOnce() {
    Ticket repair =
        Ticket.open(
            UUID.randomUUID(),
            TicketType.REPAIR,
            UUID.randomUUID(),
            TEN_AM,
            SlaPolicy.DEFAULTS.get(TicketType.REPAIR),
            OperatingHours.DEFAULT,
            ZONE);
    Ticket arrived = towOpenedAtTenAm();
    arrived.recordArrival(TEN_AM);
    Ticket closed = towOpenedAtTenAm();
    closed.close(TEN_AM);

    assertThatThrownBy(() -> repair.recordArrival(TEN_AM))
        .isInstanceOf(TicketActionRefusedException.class);
    assertThatThrownBy(() -> arrived.recordArrival(TEN_AM))
        .isInstanceOf(TicketActionRefusedException.class);
    assertThatThrownBy(() -> closed.recordArrival(TEN_AM))
        .isInstanceOf(TicketActionRefusedException.class);
  }

  @Test
  @Requirement("BRK-67")
  void onlyATowTicketMissesAnOnSiteTarget() {
    Ticket repair =
        new Ticket(
            UUID.randomUUID(),
            UUID.randomUUID(),
            TicketType.REPAIR,
            TicketStatus.OPEN,
            UUID.randomUUID(),
            TEN_AM,
            TEN_AM.plusSeconds(86_400),
            TEN_AM.plusSeconds(1800),
            null);

    assertThat(repair.markOnSiteOverdueAt(TEN_AM.plusSeconds(3600))).isFalse();
  }
}
