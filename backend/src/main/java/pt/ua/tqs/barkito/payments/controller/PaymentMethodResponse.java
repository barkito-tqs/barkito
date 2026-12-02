package pt.ua.tqs.barkito.payments.controller;

/** The end user's payment method; {@code card} is null when none is saved. */
public record PaymentMethodResponse(CardResponse card) {}
