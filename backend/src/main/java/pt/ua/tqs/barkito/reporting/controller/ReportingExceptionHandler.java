package pt.ua.tqs.barkito.reporting.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import pt.ua.tqs.barkito.reporting.models.InvalidKpiPeriodException;

/**
 * Maps KPI errors to RFC 9457 problem details: a missing or malformed date is 400 and a period
 * outside the limits is 422, each with a detail the client manager can read.
 */
@RestControllerAdvice(assignableTypes = KpiController.class)
public class ReportingExceptionHandler {

  @ExceptionHandler(InvalidKpiPeriodException.class)
  ProblemDetail invalidPeriod(InvalidKpiPeriodException e) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
  }

  @ExceptionHandler({
    MissingServletRequestParameterException.class,
    MethodArgumentTypeMismatchException.class
  })
  ProblemDetail unreadableDate(Exception e) {
    return ProblemDetail.forStatusAndDetail(
        HttpStatus.BAD_REQUEST,
        "The period needs its first and last day, from and to, as yyyy-MM-dd.");
  }
}
