package pt.ua.tqs.barkito.accounts.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import pt.ua.tqs.barkito.accounts.models.IncompleteProfileException;

/**
 * Maps accounts errors to RFC 9457 problem details. It covers every controller: the profile is read
 * from the token before any end-user endpoint runs.
 */
@RestControllerAdvice
public class AccountsExceptionHandler {

  @ExceptionHandler(IncompleteProfileException.class)
  ProblemDetail profileIncomplete(IncompleteProfileException e) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, e.getMessage());
  }
}
