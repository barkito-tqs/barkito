package pt.ua.tqs.barkito.rules.controller;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.LocalTime;
import java.util.Map;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.rules.models.RulesOfUse;

/** The rules of use in force (US-26); times are "HH:mm". */
public record RulesOfUseResponse(
    int maxTripMinutes,
    @JsonFormat(pattern = "HH:mm") LocalTime opensAt,
    @JsonFormat(pattern = "HH:mm") LocalTime closesAt,
    Map<BoatType, Integer> minDriverAge) {

  static RulesOfUseResponse from(RulesOfUse rules) {
    return new RulesOfUseResponse(
        rules.maxTripMinutes(),
        rules.operatingHours().opensAt(),
        rules.operatingHours().closesAt(),
        rules.minDriverAge());
  }
}
