package pt.ua.tqs.barkito.payments.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import pt.ua.tqs.barkito.payments.models.CardSetupRefusedException;
import pt.ua.tqs.barkito.payments.models.PaymentGatewayException;

/** Maps payments errors to RFC 9457 problem details. */
@RestControllerAdvice(assignableTypes = PaymentMethodController.class)
public class PaymentsExceptionHandler {

  @ExceptionHandler(CardSetupRefusedException.class)
  ProblemDetail setupRefused(CardSetupRefusedException e) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
  }

  @ExceptionHandler(PaymentGatewayException.class)
  ProblemDetail gatewayFailed(PaymentGatewayException e) {
    return ProblemDetail.forStatusAndDetail(
        HttpStatus.BAD_GATEWAY, "The payment provider is unavailable. Try again later.");
  }
}
