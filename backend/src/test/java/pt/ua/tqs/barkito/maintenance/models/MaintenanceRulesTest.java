package pt.ua.tqs.barkito.maintenance.models;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.EnumMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

@Requirement("BRK-58")
class MaintenanceRulesTest {

  @Test
  void theDefaultsAreFiveOpenTicketsAndTheBr18Slas() {
    MaintenanceRules rules = MaintenanceRules.DEFAULT;

    assertThat(rules.maxOpenTicketsPerTechnician()).isEqualTo(5);
    for (TicketType type : TicketType.values()) {
      assertThat(rules.slaPolicyFor(type)).isEqualTo(SlaPolicy.DEFAULTS.get(type));
    }
  }

  @Test
  @Requirement("BRK-70")
  void everyTicketTypeNeedsAnSlaPolicy() {
    Map<TicketType, SlaPolicy> policies = new EnumMap<>(SlaPolicy.DEFAULTS);
    policies.remove(TicketType.TOW);

    assertThatThrownBy(() -> new MaintenanceRules(5, policies))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("TOW");
  }

  @Test
  void aTechnicianMustBeAbleToHoldAtLeastOneTicket() {
    assertThatThrownBy(() -> new MaintenanceRules(0, SlaPolicy.DEFAULTS))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(new MaintenanceRules(1, SlaPolicy.DEFAULTS))
        .extracting(MaintenanceRules::maxOpenTicketsPerTechnician)
        .isEqualTo(1);
  }
}
