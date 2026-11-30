package pt.ua.tqs.barkito.payments.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import pt.ua.tqs.barkito.payments.application.PaymentMethodService;

/** US-16: the end user's saved card. The account is the subject of the caller's token. */
@RestController
@RequestMapping("/api/v1/payment-method")
@Tag(name = "Payment method", description = "The card an end user saves in their account")
public class PaymentMethodController {

  private final PaymentMethodService paymentMethods;

  public PaymentMethodController(PaymentMethodService paymentMethods) {
    this.paymentMethods = paymentMethods;
  }

  @Operation(
      summary = "Start saving a card",
      description =
          "Creates a card setup (a Stripe SetupIntent) that the web UI confirms with Stripe.js,"
              + " so the card details never reach Barkito. In FAKE mode no Stripe key is set and"
              + " the setup is saved as it is.")
  @ApiResponse(responseCode = "201", description = "Card setup started")
  @ApiResponse(responseCode = "502", description = "The payment gateway failed")
  @PostMapping("/setup-intent")
  @ResponseStatus(HttpStatus.CREATED)
  public CardSetupResponse startCardSetup(@AuthenticationPrincipal Jwt user) {
    return CardSetupResponse.from(paymentMethods.startCardSetup(user.getSubject()));
  }

  @Operation(
      summary = "Save the confirmed card",
      description =
          "Stores the payment method of a confirmed card setup and detaches the old card.")
  @ApiResponse(responseCode = "200", description = "The saved card")
  @ApiResponse(responseCode = "400", description = "Missing setup id")
  @ApiResponse(
      responseCode = "422",
      description = "The card setup did not succeed or belongs to another user")
  @ApiResponse(responseCode = "502", description = "The payment gateway failed")
  @PutMapping
  public CardResponse save(
      @AuthenticationPrincipal Jwt user, @Valid @RequestBody SaveCardRequest request) {
    return CardResponse.from(paymentMethods.save(user.getSubject(), request.setupId()));
  }

  @Operation(
      summary = "Get the saved card",
      description = "Brand, last 4 digits and expiry, read from the payment gateway.")
  @ApiResponse(responseCode = "200", description = "The saved card, or a null card if none")
  @ApiResponse(responseCode = "502", description = "The payment gateway failed")
  @GetMapping
  public PaymentMethodResponse get(@AuthenticationPrincipal Jwt user) {
    return new PaymentMethodResponse(
        paymentMethods.current(user.getSubject()).map(CardResponse::from).orElse(null));
  }

  @Operation(summary = "Remove the saved card")
  @ApiResponse(responseCode = "204", description = "The card is removed, or there was none")
  @ApiResponse(responseCode = "502", description = "The payment gateway failed")
  @DeleteMapping
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void remove(@AuthenticationPrincipal Jwt user) {
    paymentMethods.remove(user.getSubject());
  }
}
