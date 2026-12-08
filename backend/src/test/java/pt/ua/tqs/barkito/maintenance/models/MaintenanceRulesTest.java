package pt.ua.tqs.barkito.maintenance.models;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class MaintenanceRulesTest {

  @Test
  void theDefaultIsFiveOpenTickets() {
    assertThat(MaintenanceRules.DEFAULT.maxOpenTicketsPerTechnician()).isEqualTo(5);
  }

  @Test
  void aTechnicianMustBeAbleToHoldAtLeastOneTicket() {
    assertThatThrownBy(() -> new MaintenanceRules(0)).isInstanceOf(IllegalArgumentException.class);
    assertThat(new MaintenanceRules(1))
        .extracting(MaintenanceRules::maxOpenTicketsPerTechnician)
        .isEqualTo(1);
  }
}
