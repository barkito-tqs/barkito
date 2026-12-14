package pt.ua.tqs.barkito.config;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.context.ImportTestcontainers;
import pt.ua.tqs.barkito.PostgresTestcontainer;
import pt.ua.tqs.barkito.maintenance.models.Ticket;
import pt.ua.tqs.barkito.maintenance.repository.TicketRepository;
import pt.ua.tqs.barkito.trips.models.Trip;
import pt.ua.tqs.barkito.trips.repository.TripRepository;

/**
 * US-31: the dev profile has already seeded the history at startup; the tests look at the rows of
 * the seeder only, because other tests store trips and tickets in the same database.
 */
@SpringBootTest
@ImportTestcontainers(PostgresTestcontainer.class)
@Requirement("BRK-73")
class DevHistorySeederIT {

  @Autowired private DevHistorySeeder seeder;

  @Autowired private TripRepository trips;

  @Autowired private TicketRepository tickets;

  @Autowired private Clock clock;

  private List<Trip> seededTrips() {
    return trips.findAll().stream()
        .filter(trip -> trip.customerId().equals(DevHistorySeeder.CUSTOMER))
        .sorted(Comparator.comparing(Trip::startedAt))
        .toList();
  }

  private List<Ticket> seededTickets() {
    return tickets.findAll().stream()
        .filter(ticket -> ticket.id().toString().startsWith(DevHistorySeeder.TICKET_ID_PREFIX))
        .toList();
  }

  @Test
  void theTripsOfTheOneUserNeverOverlapAndEndedBeforeToday() {
    List<Trip> seeded = seededTrips();

    assertThat(seeded).hasSizeGreaterThan(DevHistorySeeder.DAYS);
    for (int i = 1; i < seeded.size(); i++) {
      assertThat(seeded.get(i).startedAt()).isAfter(seeded.get(i - 1).endedAt());
    }
    Instant today = LocalDate.now(clock).atStartOfDay(clock.getZone()).toInstant();
    assertThat(seeded.getLast().endedAt()).isBefore(today);
  }

  @Test
  void theTicketsAreClosedAndSomeMissedTheirDeadline() {
    List<Ticket> seeded = seededTickets();

    assertThat(seeded).isNotEmpty().noneMatch(Ticket::isOpen);
    assertThat(seeded).allMatch(ticket -> ticket.closedAt().isBefore(clock.instant()));
    assertThat(seeded).anyMatch(Ticket::isOverdue).anyMatch(ticket -> !ticket.isOverdue());
  }

  @Test
  void runningAgainSeedsNothing() {
    int tripsBefore = seededTrips().size();
    int ticketsBefore = seededTickets().size();

    seeder.run(null);

    assertThat(seededTrips()).hasSize(tripsBefore);
    assertThat(seededTickets()).hasSize(ticketsBefore);
  }
}
