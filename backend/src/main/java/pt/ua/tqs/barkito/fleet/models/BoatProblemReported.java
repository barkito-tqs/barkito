package pt.ua.tqs.barkito.fleet.models;

import java.util.Objects;
import java.util.UUID;

/**
 * US-38: an end user reported a problem with the boat when ending a trip, with a category and an
 * optional note. Published by {@code trips} after the boat went to REPAIR_REQUIRED (BR20), inside
 * the same transaction, so {@code maintenance} puts it on the boat's REPAIR ticket.
 */
public record BoatProblemReported(UUID boatId, ProblemCategory category, String note) {

  /** The longest note an end user may write, the same as a technician's note. */
  public static final int MAX_NOTE_LENGTH = 1000;

  public BoatProblemReported {
    Objects.requireNonNull(boatId);
    Objects.requireNonNull(category);
  }
}
