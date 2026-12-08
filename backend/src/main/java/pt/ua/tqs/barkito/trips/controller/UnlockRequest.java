package pt.ua.tqs.barkito.trips.controller;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import pt.ua.tqs.barkito.fleet.models.UnlockCode;
import pt.ua.tqs.barkito.trips.models.Trip;

/**
 * US-12: the code below the boat's QR code, scanned or typed, and how many people go on board
 * (BR4). Spaces around the code are ignored.
 */
public record UnlockRequest(
    @NotNull
        @Pattern(regexp = UnlockCode.PATTERN, message = "must be the 6 digits below the QR code")
        String unlockCode,
    @NotNull @Min(Trip.MIN_PASSENGERS) Integer passengers) {

  public UnlockRequest {
    unlockCode = unlockCode == null ? null : unlockCode.trim();
  }
}
