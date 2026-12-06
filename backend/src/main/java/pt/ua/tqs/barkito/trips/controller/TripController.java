package pt.ua.tqs.barkito.trips.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pt.ua.tqs.barkito.fleet.application.DockService;
import pt.ua.tqs.barkito.fleet.models.Berth;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.trips.application.NoTripInProgressException;
import pt.ua.tqs.barkito.trips.application.TripDetails;
import pt.ua.tqs.barkito.trips.application.TripService;

/**
 * End-user endpoints for the trip in progress (US-13). The customer is the subject of the token.
 */
@RestController
@RequestMapping("/api/v1/trips")
@Tag(name = "Trips", description = "An end user rides a boat and ends the trip at a dock")
public class TripController {

  private final TripService trips;
  private final DockService docks;

  public TripController(TripService trips, DockService docks) {
    this.trips = trips;
    this.docks = docks;
  }

  @Operation(summary = "The user's trip in progress")
  @ApiResponse(responseCode = "200", description = "The trip in progress")
  @ApiResponse(responseCode = "404", description = "The user has no trip in progress")
  @GetMapping("/current")
  public TripResponse current(@AuthenticationPrincipal Jwt user) {
    return trips
        .currentTrip(user.getSubject())
        .map(details -> TripResponse.from(details, freeBerthsWhereTheBoatIs(details)))
        .orElseThrow(NoTripInProgressException::new);
  }

  private List<Berth> freeBerthsWhereTheBoatIs(TripDetails details) {
    return details
        .boat()
        .status()
        .map(BoatStatus::dockId)
        .map(docks::freeBerthsAt)
        .orElse(List.of());
  }

  @Operation(
      summary = "End the user's trip",
      description =
          "US-13: ends the trip in the berth the end user chose, at the dock the boat reports"
              + " being at, locks the boat and settles the price (BR11) from the deposit. The"
              + " boat's state follows BR20.")
  @ApiResponse(responseCode = "200", description = "The trip ended, with its price")
  @ApiResponse(responseCode = "400", description = "No berth was chosen")
  @ApiResponse(responseCode = "404", description = "The user has no trip in progress")
  @ApiResponse(
      responseCode = "409",
      description =
          "BR14: the boat is not at a dock, or the berth is of another dock, out of service or"
              + " taken, or the boat refused the lock; the body has the reason and"
              + " the nearest dock with a free berth; or the boat changed meanwhile, so try again")
  @ApiResponse(responseCode = "502", description = "The payment gateway failed; try again")
  @ApiResponse(
      responseCode = "504",
      description = "The boat did not answer the lock command; the trip goes on, try again")
  @PostMapping("/current/end")
  public TripResponse end(
      @Valid @RequestBody EndTripRequest request, @AuthenticationPrincipal Jwt user) {
    return TripResponse.from(trips.endCurrentTrip(user.getSubject(), request.berthId()));
  }
}
