package pt.ua.tqs.barkito.maintenance.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import pt.ua.tqs.barkito.fleet.application.BerthNotFoundException;
import pt.ua.tqs.barkito.fleet.application.DockNotFoundException;
import pt.ua.tqs.barkito.fleet.models.BoatTransitionRefusedException;
import pt.ua.tqs.barkito.maintenance.application.DockAlreadyAssignedException;
import pt.ua.tqs.barkito.maintenance.application.FieldTechnicianNotFoundException;
import pt.ua.tqs.barkito.maintenance.application.TicketNotFoundException;
import pt.ua.tqs.barkito.maintenance.models.InvalidSlaDeadlinesException;
import pt.ua.tqs.barkito.maintenance.models.TicketActionRefusedException;

/** Maps maintenance errors to RFC 9457 problem details. */
@RestControllerAdvice(
    assignableTypes = {
      TicketController.class,
      TechnicianTicketController.class,
      FieldTechnicianController.class,
      SlaDeadlineController.class
    })
public class MaintenanceExceptionHandler {

  @ExceptionHandler({
    TicketNotFoundException.class,
    FieldTechnicianNotFoundException.class,
    DockNotFoundException.class,
    BerthNotFoundException.class
  })
  ProblemDetail notFound(RuntimeException e) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
  }

  /** The ticket, its boat or the dock is in a state that does not allow the action. */
  @ExceptionHandler({
    TicketActionRefusedException.class,
    BoatTransitionRefusedException.class,
    DockAlreadyAssignedException.class
  })
  ProblemDetail conflict(RuntimeException e) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
  }

  /** SLA deadlines outside their limits (US-28, BR18). */
  @ExceptionHandler(InvalidSlaDeadlinesException.class)
  ProblemDetail invalidSlaDeadlines(InvalidSlaDeadlinesException e) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
  }
}
