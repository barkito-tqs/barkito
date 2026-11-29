package pt.ua.tqs.barkito.trips.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.trips.application.NoActiveReservationException;
import pt.ua.tqs.barkito.trips.application.ReservationService;
import pt.ua.tqs.barkito.trips.models.Reservation;

/** End-user endpoints to reserve a boat (US-10). The customer is the subject of the token. */
@RestController
@RequestMapping("/api/v1/reservations")
@Tag(name = "Reservations", description = "An end user holds a boat before unlocking it")
public class ReservationController {

  private final ReservationService reservations;
  private final BoatService boats;

  public ReservationController(ReservationService reservations, BoatService boats) {
    this.reservations = reservations;
    this.boats = boats;
  }

  @Operation(
      summary = "Reserve a boat",
      description =
          "US-10: holds the boat for 15 minutes (BR8), at no charge. Checks BR5 and BR3 (409), then"
              + " BR2, BR9, BR6 and BR1 (422).")
  @ApiResponse(responseCode = "201", description = "The boat is reserved")
  @ApiResponse(responseCode = "400", description = "The boat id is missing or not a UUID")
  @ApiResponse(responseCode = "404", description = "The boat does not exist")
  @ApiResponse(
      responseCode = "409",
      description = "The boat cannot be reserved (BR5) or the user already has a boat (BR3)")
  @ApiResponse(
      responseCode = "422",
      description = "Age (BR1), payment (BR2), opening hours (BR6) or expired reservations (BR9)")
  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public ReservationResponse reserve(
      @Valid @RequestBody ReserveBoatRequest request, @AuthenticationPrincipal Jwt user) {
    return toResponse(reservations.reserve(user.getSubject(), request.boatId()));
  }

  @Operation(summary = "The user's active reservation")
  @ApiResponse(responseCode = "200", description = "The active reservation")
  @ApiResponse(responseCode = "404", description = "The user has no active reservation")
  @GetMapping("/current")
  public ReservationResponse current(@AuthenticationPrincipal Jwt user) {
    return reservations
        .current(user.getSubject())
        .map(this::toResponse)
        .orElseThrow(NoActiveReservationException::new);
  }

  private ReservationResponse toResponse(Reservation reservation) {
    String boatCode = boats.findById(reservation.boatId()).map(Boat::code).orElse(null);
    return ReservationResponse.from(reservation, boatCode);
  }
}
