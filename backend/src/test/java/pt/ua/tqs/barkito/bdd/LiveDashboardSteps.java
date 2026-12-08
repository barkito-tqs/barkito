package pt.ua.tqs.barkito.bdd;

import io.cucumber.java.en.Then;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.assertj.core.api.Assertions;
import pt.ua.tqs.barkito.alerts.models.DashboardChange;
import pt.ua.tqs.barkito.alerts.models.DashboardChanged;
import pt.ua.tqs.barkito.fleet.repository.BoatRepository;
import pt.ua.tqs.barkito.maintenance.models.Ticket;
import pt.ua.tqs.barkito.maintenance.repository.TicketRepository;

/**
 * Steps of live_dashboard.feature (US-30). The changes are read from {@link RecordingAlertChannel},
 * which stands in for the WebSocket.
 */
public class LiveDashboardSteps {

  private final RecordingAlertChannel channel;
  private final BoatRepository boats;
  private final TicketRepository tickets;

  public LiveDashboardSteps(
      RecordingAlertChannel channel, BoatRepository boats, TicketRepository tickets) {
    this.channel = channel;
    this.boats = boats;
    this.tickets = tickets;
  }

  @Then("the operator dashboard is told that the boat {string} changed")
  public void theDashboardIsToldTheBoatChanged(String code) {
    UUID boat = boats.findByCode(code).orElseThrow().id();
    Assertions.assertThat(channel.dashboardChanges())
        .contains(new DashboardChanged(DashboardChange.FLEET, boat));
  }

  @Then("the operator dashboard is told that the tickets of the boat {string} changed")
  public void theDashboardIsToldTheTicketsChanged(String code) {
    UUID boat = boats.findByCode(code).orElseThrow().id();
    Set<UUID> ticketsOfTheBoat =
        tickets.findAll().stream()
            .filter(t -> t.boatId().equals(boat))
            .map(Ticket::id)
            .collect(Collectors.toSet());
    Assertions.assertThat(channel.dashboardChanges())
        .anyMatch(
            change ->
                change.what() == DashboardChange.TICKETS
                    && ticketsOfTheBoat.contains(change.subjectId()));
  }
}
