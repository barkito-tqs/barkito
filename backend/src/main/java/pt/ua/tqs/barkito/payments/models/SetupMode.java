package pt.ua.tqs.barkito.payments.models;

/**
 * How the web UI confirms a card setup: with Stripe.js, or straight away against the fake gateway
 * that runs when no Stripe key is configured.
 */
public enum SetupMode {
  STRIPE,
  FAKE
}
