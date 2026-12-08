package pt.ua.tqs.barkito.maintenance.models;

import java.util.Objects;
import pt.ua.tqs.barkito.fleet.models.ProblemCategory;

/** US-38: what the end user reported on a REPAIR ticket; the note is null when they wrote none. */
public record ReportedProblem(ProblemCategory category, String note) {

  public ReportedProblem {
    Objects.requireNonNull(category);
  }
}
