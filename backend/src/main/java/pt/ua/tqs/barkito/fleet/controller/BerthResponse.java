package pt.ua.tqs.barkito.fleet.controller;

import java.util.UUID;
import pt.ua.tqs.barkito.fleet.models.Berth;

public record BerthResponse(UUID id, int number, boolean inService) {

  static BerthResponse from(Berth berth) {
    return new BerthResponse(berth.id(), berth.number(), berth.inService());
  }
}
