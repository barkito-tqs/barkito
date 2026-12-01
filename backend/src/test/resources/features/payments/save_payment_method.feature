@BRK-54
Feature: Save a payment method
  As an end user, I want to save a card in my account,
  so that I can reserve and unlock boats without typing it every time.

  The scenarios run against the fake payment gateway, which accepts every card setup with a
  Visa test card. They ask the account check that reserving (US-10, see reserve_boat.feature)
  and unlocking (US-12) call.

  @BRK-1192
  Scenario: A saved card lets the end user reserve and unlock
    Given an end user without a saved card
    When the end user saves a card
    Then the end user's card is a "visa" ending in "4242"
    And the end user can reserve or unlock a boat

  @BR2 @BRK-1193
  Scenario: Without a saved card, reserving and unlocking are refused
    Given an end user without a saved card
    Then the end user cannot reserve or unlock a boat

  @BR2 @BRK-1194
  Scenario: After the card is removed, reserving and unlocking are refused again
    Given an end user with a saved card
    When the end user removes the card
    Then the end user has no saved card
    And the end user cannot reserve or unlock a boat

  @BR2 @BRK-1195
  Scenario Outline: A pending debt blocks reserving and unlocking
    Given an end user with a saved card and a debt of <debt> €
    Then the end user <outcome> reserve or unlock a boat

    Examples:
      | debt | outcome |
      | 0.00 | can     |
      | 0.01 | cannot  |

  @BR2 @BRK-1196
  Scenario Outline: A card is valid until the end of its expiry month
    Given today is 2026-11-30
    And an end user with a saved card that expires in <expiry>
    Then the end user <outcome> reserve or unlock a boat

    Examples:
      | expiry  | outcome |
      | 2026-11 | can     |
      | 2026-10 | cannot  |
