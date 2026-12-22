package pt.ua.tqs.barkito.trips.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import pt.ua.tqs.barkito.accounts.models.EndUserProfile;
import pt.ua.tqs.barkito.fleet.application.DockService;
import pt.ua.tqs.barkito.fleet.models.Berth;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.trips.application.NoTripInProgressException;
import pt.ua.tqs.barkito.trips.application.TripDetails;
import pt.ua.tqs.barkito.trips.application.TripService;
import pt.ua.tqs.barkito.trips.application.UnlockService;

/**
 * End-user endpoints to unlock a boat (US-12) and for the trip in progress (US-13). The customer is
 * the subject of the token.
 */
@RestController
@RequestMapping("/api/v1/trips")
@Tag(name = "Trips", description = "An end user rides a boat and ends the trip at a dock")
public class TripController {

  private final TripService trips;
  private final DockService docks;
  private final UnlockService unlocks;

  public TripController(TripService trips, DockService docks, UnlockService unlocks) {
    this.trips = trips;
    this.docks = docks;
    this.unlocks = unlocks;
  }

  @Operation(
      summary = "Unlock a boat and start a trip",
      description =
          "US-12: the end user at the boat scans its QR code or types the code below it. Their"
              + " reservation of the boat becomes the trip and its hold fee is added to it (BR8);"
              + " without one, BR1, BR2, BR3, BR5 and BR6 apply. BR4 limits the passengers. The"
              + " deposit is held (BR13) before the boat is unlocked.")
  @ApiResponse(responseCode = "201", description = "The boat is unlocked and the trip started")
  @ApiResponse(responseCode = "400", description = "The code is not 6 digits, or no passengers")
  @ApiResponse(responseCode = "404", description = "No boat has this code; nothing was sent")
  @ApiResponse(
      responseCode = "429",
      description = "5 invalid codes within 10 minutes; the user waits before trying again")
  @ApiResponse(
      responseCode = "409",
      description =
          "The boat is reserved by another user, not available, or was just taken; the user"
              + " already has a boat (BR3); their reservation expired (BR8); or the boat refused"
              + " the unlock, with the boat's reason")
  @ApiResponse(
      responseCode = "422",
      description = "A rule refused it (BR1, BR2, BR4, BR6), named in rule; or the card declined")
  @ApiResponse(responseCode = "502", description = "The payment gateway failed; try again")
  @ApiResponse(
      responseCode = "504",
      description = "The boat did not answer; the deposit was released, try again")
  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public TripResponse unlock(@Valid @RequestBody UnlockRequest request, EndUserProfile user) {
    return TripResponse.from(
        unlocks.unlock(user.idpSubject(), request.unlockCode(), request.passengers()));
  }

  @Operation(
      summary = "The user's past trips",
      description =
          "US-29: the end user's ended trips, the last one to end first, each with the docks it"
              + " went from and to and its price as charged: unlock fee, minutes, overtime and"
              + " hold fee (BR8, BR11, BR12). Trips ended before the breakdown was kept are left"
              + " out.")
  @ApiResponse(responseCode = "200", description = "The past trips, possibly none")
  @GetMapping
  public List<PastTripResponse> pastTrips(EndUserProfile user) {
    return trips.pastTrips(user.idpSubject()).stream().map(PastTripResponse::from).toList();
  }

  @Operation(summary = "The user's trip in progress")
  @ApiResponse(responseCode = "200", description = "The trip in progress")
  @ApiResponse(responseCode = "404", description = "The user has no trip in progress")
  @GetMapping("/current")
  public TripResponse current(EndUserProfile user) {
    return trips
        .currentTrip(user.idpSubject())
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
              + " taken, or the dock is at its berth limit, or the boat refused the lock; the body has the reason and"
              + " the nearest dock with a free berth; or the boat changed meanwhile, so try again")
  @ApiResponse(responseCode = "502", description = "The payment gateway failed; try again")
  @ApiResponse(
      responseCode = "504",
      description = "The boat did not answer the lock command; the trip goes on, try again")
  @PostMapping("/current/end")
  public TripResponse end(@Valid @RequestBody EndTripRequest request, EndUserProfile user) {
    ProblemRequest problem = request.problem();
    return TripResponse.from(
        problem == null
            ? trips.endCurrentTrip(user.idpSubject(), request.berthId(), null, null)
            : trips.endCurrentTrip(
                user.idpSubject(), request.berthId(), problem.category(), problem.note()));
  }
}
