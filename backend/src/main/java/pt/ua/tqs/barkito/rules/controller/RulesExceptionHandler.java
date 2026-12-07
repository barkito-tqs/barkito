package pt.ua.tqs.barkito.rules.controller;

import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import pt.ua.tqs.barkito.rules.models.InvalidRulesOfUseException;

/**
 * Maps rules of use errors to RFC 9457 problem details: a malformed body is 400 and values outside
 * the limits are 422, each with a detail the client manager can read.
 */
@RestControllerAdvice(assignableTypes = RulesOfUseController.class)
public class RulesExceptionHandler {

  @ExceptionHandler(InvalidRulesOfUseException.class)
  ProblemDetail invalidRules(InvalidRulesOfUseException e) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
  }

  /** A field that is missing or out of its type's range. */
  @ExceptionHandler(MethodArgumentNotValidException.class)
  ProblemDetail invalidField(MethodArgumentNotValidException e) {
    String fields =
        e.getBindingResult().getFieldErrors().stream()
            .map(FieldError::getField)
            .distinct()
            .sorted()
            .collect(Collectors.joining(", "));
    return ProblemDetail.forStatusAndDetail(
        HttpStatus.BAD_REQUEST, "These rules of use are missing or invalid: " + fields + ".");
  }

  /** A body that cannot be read: not JSON, a time not in HH:mm or an unknown boat type. */
  @ExceptionHandler(HttpMessageNotReadableException.class)
  ProblemDetail unreadable(HttpMessageNotReadableException e) {
    return ProblemDetail.forStatusAndDetail(
        HttpStatus.BAD_REQUEST,
        "The rules of use could not be read: times are HH:mm and the minimum ages are given for"
            + " STANDARD and XL only.");
  }
}
