package pt.ua.tqs.barkito.fleet.models;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** US-38: the problem an end user reports with the boat when ending a trip. */
@Requirement("BRK-61")
class BoatProblemReportedTest {

  @Test
  void keepsTheBoatTheCategoryAndTheNote() {
    UUID boat = UUID.randomUUID();

    BoatProblemReported report = new BoatProblemReported(boat, ProblemCategory.ENGINE, "Noisy");

    assertThat(report.boatId()).isEqualTo(boat);
    assertThat(report.category()).isEqualTo(ProblemCategory.ENGINE);
    assertThat(report.note()).isEqualTo("Noisy");
  }

  @Test
  void aReportNeedsItsBoat() {
    assertThatThrownBy(() -> new BoatProblemReported(null, ProblemCategory.HULL, null))
        .isInstanceOf(NullPointerException.class);
  }

  @Test
  void aReportNeedsItsCategory() {
    assertThatThrownBy(() -> new BoatProblemReported(UUID.randomUUID(), null, null))
        .isInstanceOf(NullPointerException.class);
  }

  @Test
  void theCategoriesAreTheFourOfTheStory() {
    assertThat(ProblemCategory.values())
        .containsExactly(
            ProblemCategory.ENGINE,
            ProblemCategory.HULL,
            ProblemCategory.BATTERY,
            ProblemCategory.OTHER);
  }
}
