package pt.ua.tqs.barkito.fleet.controller;

import java.util.UUID;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.models.RetirementReason;

public record BoatResponse(
    UUID id,
    String code,
    BoatType type,
    BoatState state,
    UUID homeDockId,
    UUID berthId,
    RetirementReason retirementReason,
    BoatStatusResponse status) {

  static BoatResponse from(Boat boat) {
    return new BoatResponse(
        boat.id(),
        boat.code(),
        boat.type(),
        boat.state(),
        boat.homeDockId(),
        boat.berthId().orElse(null),
        boat.retirementReason().orElse(null),
        boat.status().map(BoatStatusResponse::from).orElse(null));
  }
}
