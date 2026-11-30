package pt.ua.tqs.barkito.payments.controller;

import pt.ua.tqs.barkito.payments.models.CardSummary;

/** The saved card as the end user sees it. */
public record CardResponse(String brand, String last4, int expiryMonth, int expiryYear) {

  public static CardResponse from(CardSummary card) {
    return new CardResponse(card.brand(), card.last4(), card.expiryMonth(), card.expiryYear());
  }
}
