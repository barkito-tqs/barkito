package pt.ua.tqs.barkito.reporting.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import pt.ua.tqs.barkito.reporting.models.InvalidMetricsWindowException;
import pt.ua.tqs.barkito.reporting.models.MetricsUnavailableException;

/**
 * Maps technical metric errors to RFC 9457 problem details: an unknown window is 400 and a store
 * that cannot answer is 503, each with a detail the client manager can read.
 */
@RestControllerAdvice(assignableTypes = TechnicalMetricsController.class)
public class TechnicalMetricsExceptionHandler {

  @ExceptionHandler(InvalidMetricsWindowException.class)
  ProblemDetail invalidWindow(InvalidMetricsWindowException e) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
  }

  @ExceptionHandler(MetricsUnavailableException.class)
  ProblemDetail unavailable(MetricsUnavailableException e) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, e.getMessage());
  }
}
