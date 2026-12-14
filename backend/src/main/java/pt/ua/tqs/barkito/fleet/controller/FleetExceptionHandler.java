package pt.ua.tqs.barkito.fleet.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import pt.ua.tqs.barkito.fleet.application.BerthNotFoundException;
import pt.ua.tqs.barkito.fleet.application.BoatNotFoundException;
import pt.ua.tqs.barkito.fleet.application.DockNotFoundException;
import pt.ua.tqs.barkito.fleet.application.DuplicateBoatCodeException;
import pt.ua.tqs.barkito.fleet.application.DuplicateDockNameException;
import pt.ua.tqs.barkito.fleet.models.BoatTransitionRefusedException;
import pt.ua.tqs.barkito.fleet.models.InvalidBerthCountException;

/** Maps fleet errors to RFC 9457 problem details. */
@RestControllerAdvice(
    assignableTypes = {
      BoatController.class,
      AvailableBoatController.class,
      DockController.class,
      BerthLimitController.class
    })
public class FleetExceptionHandler {

  @ExceptionHandler(DuplicateBoatCodeException.class)
  ProblemDetail duplicateCode(DuplicateBoatCodeException e) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
  }

  @ExceptionHandler(DockNotFoundException.class)
  ProblemDetail dockNotFound(DockNotFoundException e) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
  }

  @ExceptionHandler(BerthNotFoundException.class)
  ProblemDetail berthNotFound(BerthNotFoundException e) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
  }

  @ExceptionHandler(BoatNotFoundException.class)
  ProblemDetail boatNotFound(BoatNotFoundException e) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
  }

  @ExceptionHandler(BoatTransitionRefusedException.class)
  ProblemDetail transitionRefused(BoatTransitionRefusedException e) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
  }

  @ExceptionHandler(DuplicateDockNameException.class)
  ProblemDetail duplicateDockName(DuplicateDockNameException e) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
  }

  @ExceptionHandler(InvalidBerthCountException.class)
  ProblemDetail invalidBerthCount(InvalidBerthCountException e) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
  }
}
