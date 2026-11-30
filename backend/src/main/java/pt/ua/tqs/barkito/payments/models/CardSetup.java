package pt.ua.tqs.barkito.payments.models;

/**
 * A card setup started at the payment gateway (a Stripe SetupIntent). The web UI confirms it with
 * the client secret, so the card details go straight to the gateway and never reach Barkito.
 */
public record CardSetup(String id, String clientSecret, SetupMode mode) {}
