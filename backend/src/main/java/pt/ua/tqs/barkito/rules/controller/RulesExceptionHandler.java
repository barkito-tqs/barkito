package pt.ua.tqs.barkito.rules.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import pt.ua.tqs.barkito.rules.models.InvalidRulesOfUseException;

/** Maps rules of use errors to RFC 9457 problem details. */
@RestControllerAdvice(assignableTypes = RulesOfUseController.class)
public class RulesExceptionHandler {

  @ExceptionHandler(InvalidRulesOfUseException.class)
  ProblemDetail invalidRules(InvalidRulesOfUseException e) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
  }
}
