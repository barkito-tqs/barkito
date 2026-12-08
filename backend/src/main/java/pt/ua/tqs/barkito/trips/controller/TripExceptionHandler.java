package pt.ua.tqs.barkito.trips.controller;

import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import pt.ua.tqs.barkito.fleet.models.BoatTransitionRefusedException;
import pt.ua.tqs.barkito.payments.models.DepositDeclinedException;
import pt.ua.tqs.barkito.payments.models.PaymentGatewayException;
import pt.ua.tqs.barkito.trips.application.ActiveBoatExistsException;
import pt.ua.tqs.barkito.trips.application.BoatNotBookableException;
import pt.ua.tqs.barkito.trips.application.BoatReservedException;
import pt.ua.tqs.barkito.trips.application.NoTripInProgressException;
import pt.ua.tqs.barkito.trips.application.NotTheReservedBoatException;
import pt.ua.tqs.barkito.trips.application.ReservationNotActiveException;
import pt.ua.tqs.barkito.trips.application.TooManyUnlockAttemptsException;
import pt.ua.tqs.barkito.trips.application.TripEndRefusedException;
import pt.ua.tqs.barkito.trips.application.UnknownUnlockCodeException;
import pt.ua.tqs.barkito.trips.application.UnlockRefusedException;
import pt.ua.tqs.barkito.trips.models.ReservationExpiredException;
import pt.ua.tqs.barkito.trips.port.BoatCommandRejectedException;
import pt.ua.tqs.barkito.trips.port.BoatCommandTimeoutException;

/** Maps trip errors to RFC 9457 problem details. */
@RestControllerAdvice(assignableTypes = TripController.class)
public class TripExceptionHandler {

  @ExceptionHandler(NoTripInProgressException.class)
  ProblemDetail noTripInProgress(NoTripInProgressException e) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
  }

  /** BR14: the reason, and the nearest dock with a free berth when there is one. */
  @ExceptionHandler(TripEndRefusedException.class)
  ProblemDetail endRefused(TripEndRefusedException e) {
    ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
    problem.setProperty("reason", e.reason());
    e.nearestDock()
        .ifPresent(
            nearest -> problem.setProperty("nearestDock", NearestDockResponse.from(nearest)));
    return problem;
  }

  /**
   * Another request changed the boat (a telemetry reading) while the trip was ending, so nothing
   * was ended and the user can try again.
   */
  @ExceptionHandler(OptimisticLockingFailureException.class)
  ProblemDetail changedMeanwhile(OptimisticLockingFailureException e) {
    return ProblemDetail.forStatusAndDetail(
        HttpStatus.CONFLICT, "The boat changed while the trip was ending. Try again.");
  }

  /** Nothing was charged or changed, so the user can try again. */
  @ExceptionHandler(PaymentGatewayException.class)
  ProblemDetail paymentGatewayFailed(PaymentGatewayException e) {
    return ProblemDetail.forStatusAndDetail(
        HttpStatus.BAD_GATEWAY, "The payment could not be completed. Try again.");
  }

  /**
   * The boat refused the command, so nothing changed; the body has the boat's reason. The detail
   * names no boat, so an unlock code does not tell which boat it belongs to (US-12); the boat code
   * stays in the exception, for the server's logs.
   */
  @ExceptionHandler(BoatCommandRejectedException.class)
  ProblemDetail boatRefused(BoatCommandRejectedException e) {
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(
            HttpStatus.CONFLICT, "The boat did not carry out the command. Try again.");
    problem.setProperty("reason", e.reason());
    return problem;
  }

  /** The boat did not answer the command, so nothing changed and the user can try again. */
  @ExceptionHandler(BoatCommandTimeoutException.class)
  ProblemDetail boatSilent(BoatCommandTimeoutException e) {
    return ProblemDetail.forStatusAndDetail(
        HttpStatus.GATEWAY_TIMEOUT, "The boat did not answer. Try again.");
  }

  /** US-12: the account typed too many invalid codes lately, so it waits. */
  @ExceptionHandler(TooManyUnlockAttemptsException.class)
  ProblemDetail tooManyAttempts(TooManyUnlockAttemptsException e) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS, e.getMessage());
  }

  /** US-12: no boat has this unlock code. */
  @ExceptionHandler(UnknownUnlockCodeException.class)
  ProblemDetail unknownCode(UnknownUnlockCodeException e) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
  }

  /**
   * US-12: the boat is reserved by another user, is not available, or was just taken; the user
   * already has a boat (BR3); or their reservation just expired (BR8) or ended meanwhile.
   */
  @ExceptionHandler({
    BoatReservedException.class,
    NotTheReservedBoatException.class,
    BoatNotBookableException.class,
    BoatTransitionRefusedException.class,
    ActiveBoatExistsException.class,
    ReservationExpiredException.class,
    ReservationNotActiveException.class
  })
  ProblemDetail unlockConflict(RuntimeException e) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
  }

  /** US-12: a rule refused the unlock; the body names it. */
  @ExceptionHandler(UnlockRefusedException.class)
  ProblemDetail unlockRefused(UnlockRefusedException e) {
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
    problem.setProperty("rule", e.rule());
    return problem;
  }

  /** BR13: the card declined the deposit, so the boat was not unlocked. */
  @ExceptionHandler(DepositDeclinedException.class)
  ProblemDetail depositDeclined(DepositDeclinedException e) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
  }
}
