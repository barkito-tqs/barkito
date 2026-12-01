@BRK-57
Feature: Hold fee for cancelled or expired reservations
  As an operator, I want the hold fee of cancelled and expired reservations to be charged to the
  saved payment method, so that holding a boat is paid even when no trip follows.

  The hold fee is recorded when the reservation ends and charged off-session soon after, since no
  deposit exists yet. The fake payment gateway declines every payment of the card "pm_fake_decline".

  Background:
    Given the dock "Old Market" exists
    And the boat "C-01" of type "STANDARD" is AVAILABLE at the dock "Old Market" with 80 % battery
    And it is 10:00
    And the user has a saved payment method

  @BR8 @BRK-1185
  Scenario: The hold fee of an expired reservation is charged to the saved card
    Given the user has reserved the boat "C-01"
    And 15:00 have passed
    And the reservation is EXPIRED with a hold fee of 3.75 €
    When the hold fees are charged
    Then 3.75 € is charged to the user's card for the reservation
    And the user's debt is 0.00 €

  @BR2 @BR8 @BRK-1186
  Scenario: A hold fee the card declines becomes debt
    Given the user has reserved the boat "C-01"
    And the user's card now declines payments
    When the user cancels the reservation after 4:20
    And the hold fees are charged
    Then the hold fee of 1.25 € is declined
    And the user's debt is 1.25 €
    And the user may no longer reserve or unlock a boat
