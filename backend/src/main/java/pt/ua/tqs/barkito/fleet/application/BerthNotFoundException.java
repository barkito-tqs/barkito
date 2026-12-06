package pt.ua.tqs.barkito.fleet.application;

import java.util.UUID;

public class BerthNotFoundException extends RuntimeException {

  public BerthNotFoundException(UUID berthId) {
    super("Berth " + berthId + " does not exist.");
  }
}
