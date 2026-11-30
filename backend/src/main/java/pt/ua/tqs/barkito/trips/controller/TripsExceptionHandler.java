package pt.ua.tqs.barkito.trips.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import pt.ua.tqs.barkito.fleet.application.BoatNotFoundException;
import pt.ua.tqs.barkito.fleet.models.BoatTransitionRefusedException;
import pt.ua.tqs.barkito.trips.application.ActiveBoatExistsException;
import pt.ua.tqs.barkito.trips.application.BoatNotBookableException;
import pt.ua.tqs.barkito.trips.application.NoActiveReservationException;
import pt.ua.tqs.barkito.trips.application.NoReservationException;
import pt.ua.tqs.barkito.trips.application.ReservationNotActiveException;
import pt.ua.tqs.barkito.trips.application.ReservationNotFoundException;
import pt.ua.tqs.barkito.trips.application.ReservationPendingException;
import pt.ua.tqs.barkito.trips.application.ReservationRefusedException;

/** Maps reservation errors to RFC 9457 problem details. */
@RestControllerAdvice(assignableTypes = ReservationController.class)
public class TripsExceptionHandler {

  @ExceptionHandler(BoatNotFoundException.class)
  ProblemDetail boatNotFound(BoatNotFoundException e) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
  }

  @ExceptionHandler(NoActiveReservationException.class)
  ProblemDetail noActiveReservation(NoActiveReservationException e) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
  }

  @ExceptionHandler(NoReservationException.class)
  ProblemDetail noReservation(NoReservationException e) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
  }

  @ExceptionHandler(ReservationNotFoundException.class)
  ProblemDetail reservationNotFound(ReservationNotFoundException e) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
  }

  @ExceptionHandler(ReservationNotActiveException.class)
  ProblemDetail reservationEnded(ReservationNotActiveException e) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
  }

  @ExceptionHandler(ReservationPendingException.class)
  ProblemDetail reservationPending(ReservationPendingException e) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
  }

  @ExceptionHandler(BoatNotBookableException.class)
  ProblemDetail notBookable(BoatNotBookableException e) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
  }

  /** Another reservation took the boat between the check and the change (SLO4). */
  @ExceptionHandler(BoatTransitionRefusedException.class)
  ProblemDetail lostTheRace(BoatTransitionRefusedException e) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
  }

  @ExceptionHandler(ActiveBoatExistsException.class)
  ProblemDetail activeBoatExists(ActiveBoatExistsException e) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
  }

  @ExceptionHandler(ReservationRefusedException.class)
  ProblemDetail refused(ReservationRefusedException e) {
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
    problem.setProperty("rule", e.rule());
    return problem;
  }
}
