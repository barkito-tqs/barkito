package pt.ua.tqs.barkito.reporting.models;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.List;
import org.junit.jupiter.api.Test;

@Requirement("BRK-74")
class MetricsWindowTest {

  @Test
  void eachCodeNamesItsWindow() {
    assertThat(MetricsWindow.fromCode("1h")).isEqualTo(MetricsWindow.LAST_HOUR);
    assertThat(MetricsWindow.fromCode("24h")).isEqualTo(MetricsWindow.LAST_DAY);
    assertThat(MetricsWindow.fromCode("7d")).isEqualTo(MetricsWindow.LAST_WEEK);
  }

  @Test
  void anyOtherCodeIsRefused() {
    for (String code : List.of("2h", "30d", "", "24H")) {
      assertThatThrownBy(() -> MetricsWindow.fromCode(code))
          .isInstanceOf(InvalidMetricsWindowException.class)
          .hasMessage("The window must be 1h, 24h or 7d.");
    }
  }
}
