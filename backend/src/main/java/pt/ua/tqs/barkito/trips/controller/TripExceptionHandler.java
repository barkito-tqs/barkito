package pt.ua.tqs.barkito.trips.controller;

import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import pt.ua.tqs.barkito.payments.models.PaymentGatewayException;
import pt.ua.tqs.barkito.trips.application.NoTripInProgressException;
import pt.ua.tqs.barkito.trips.application.TripEndRefusedException;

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

  /** The trip did not end, so the user can try again. */
  @ExceptionHandler(PaymentGatewayException.class)
  ProblemDetail paymentGatewayFailed(PaymentGatewayException e) {
    return ProblemDetail.forStatusAndDetail(
        HttpStatus.BAD_GATEWAY, "The payment could not be settled. Try ending the trip again.");
  }
}
