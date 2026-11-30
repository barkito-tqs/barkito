package pt.ua.tqs.barkito.payments.controller;

import pt.ua.tqs.barkito.payments.models.CardSetup;
import pt.ua.tqs.barkito.payments.models.SetupMode;

/** A started card setup: the web UI confirms it with Stripe.js, or directly in FAKE mode. */
public record CardSetupResponse(String setupId, String clientSecret, SetupMode mode) {

  public static CardSetupResponse from(CardSetup setup) {
    return new CardSetupResponse(setup.id(), setup.clientSecret(), setup.mode());
  }
}
