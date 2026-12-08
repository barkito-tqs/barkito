@BRK-56
Feature: Trip price
  As an end user, I want to pay an unlock fee plus a price per started minute,
  so that the price matches how long I used the boat.

  The scenarios price trips directly: unlocking (US-12) converts the reservation, and ending a
  trip (US-13) prices it and settles the deposit with that amount.

  @BR11 @BRK-1473
  Scenario Outline: A trip pays the unlock fee and every started minute
    When a trip on a <type> boat lasts <lasted>
    Then the trip costs <price> €

    Examples:
      | type     | lasted | price |
      | STANDARD | 12:20  | 7.50  |
      | XL       | 12:20  | 15.00 |
      | STANDARD | 0:00   | 1.50  |

  @BR8 @BR11 @BRK-1474
  Scenario: The hold fee of the reservation is added to the trip
    Given a STANDARD boat is reserved
    When the reserved boat is unlocked after 4:20 of hold
    And the trip on it lasts 12:20
    Then the trip costs 8.75 €

  @BR8 @BRK-1475
  Scenario: A reserved boat cannot be unlocked from 15:00 of hold on
    Given a STANDARD boat is reserved
    When the reserved boat is unlocked after 15:00 of hold
    Then the unlock is refused and the reservation expires with a hold fee of 3.75 €
