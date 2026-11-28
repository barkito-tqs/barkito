package pt.ua.tqs.barkito.maintenance.adapter.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import pt.ua.tqs.barkito.fleet.domain.BoatTransitionRefusedException;
import pt.ua.tqs.barkito.maintenance.application.FieldTechnicianNotFoundException;
import pt.ua.tqs.barkito.maintenance.application.TicketNotFoundException;
import pt.ua.tqs.barkito.maintenance.domain.TicketActionRefusedException;

/** Maps maintenance errors to RFC 9457 problem details. */
@RestControllerAdvice(assignableTypes = {TicketController.class, TechnicianTicketController.class})
public class MaintenanceExceptionHandler {

  @ExceptionHandler({TicketNotFoundException.class, FieldTechnicianNotFoundException.class})
  ProblemDetail notFound(RuntimeException e) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
  }

  /** The ticket or its boat is in a state that does not allow the action. */
  @ExceptionHandler({TicketActionRefusedException.class, BoatTransitionRefusedException.class})
  ProblemDetail conflict(RuntimeException e) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
  }
}
