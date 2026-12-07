package pt.ua.tqs.barkito.trips.controller;

import pt.ua.tqs.barkito.trips.models.TripPrice;

/**
 * The price of an ended trip, shown apart: the unlock fee, the minutes up to the maximum, the
 * overtime minutes past it and the hold fee of its reservation, then the total, in cents (BR8,
 * BR11, BR12).
 */
public record TripPriceResponse(
    int unlockCents,
    int normalMinutes,
    int minutesCents,
    int overtimeMinutes,
    int overtimeCents,
    int holdFeeCents,
    int totalCents) {

  static TripPriceResponse from(TripPrice price) {
    return new TripPriceResponse(
        price.unlockCents(),
        price.normalMinutes(),
        price.minutesCents(),
        price.overtimeMinutes(),
        price.overtimeCents(),
        price.holdFeeCents(),
        price.totalCents());
  }
}
