package pt.ua.tqs.barkito.rules.controller;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.LocalTime;
import java.util.Map;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.rules.models.RulesOfUse;

/** The rules of use the client manager sends (US-26); times are "HH:mm". */
public record RulesOfUseRequest(
    @NotNull @Positive Integer maxTripMinutes,
    @NotNull @JsonFormat(pattern = "HH:mm") LocalTime opensAt,
    @NotNull @JsonFormat(pattern = "HH:mm") LocalTime closesAt,
    @NotNull Map<BoatType, @NotNull Integer> minDriverAge) {

  /** The rules, with their limits checked. */
  RulesOfUse toRules() {
    return RulesOfUse.of(maxTripMinutes, opensAt, closesAt, minDriverAge);
  }
}
