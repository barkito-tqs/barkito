@BRK-55
Feature: Deposit held and settled
  As an operator, I want a deposit to be held on the user's card during each trip,
  so that the trip is paid even if something goes wrong.

  The scenarios run against the payments side only, with the fake payment gateway: unlocking
  (US-12) calls the deposit hold before the unlock command, and ending a trip (US-13) settles it
  with the amount due. The fake declines every payment of the card "pm_fake_decline".

  @BR13 @BRK-1197
  Scenario Outline: The deposit of the boat type is held when the trip starts
    Given an end user whose card accepts payments
    When a trip on a <type> boat starts
    Then a deposit of <deposit> € is held on the card

    Examples:
      | type     | deposit |
      | STANDARD | 30.00   |
      | XL       | 60.00   |

  @BR13 @BRK-1198
  Scenario Outline: The amount due is captured up to the deposit and the rest is released
    Given an end user whose card accepts payments
    And a trip on a STANDARD boat has started
    When the trip ends with <due> € due
    Then <captured> € of the deposit is captured and <released> € is released
    And nothing else is charged to the card
    And the end user's debt is 0.00 €

    Examples:
      | due   | captured | released |
      | 29.99 | 29.99    | 0.01     |
      | 30.00 | 30.00    | 0.00     |
      | 0.00  | 0.00     | 30.00    |

  @BR2 @BR13 @BRK-1199
  Scenario: The amount above the deposit is charged to the card at once
    Given an end user whose card accepts payments
    And a trip on a STANDARD boat has started
    When the trip ends with 30.01 € due
    Then 30.00 € of the deposit is captured and 0.00 € is released
    And 0.01 € is charged to the card
    And the end user's debt is 0.00 €
    And the end user may still reserve or unlock a boat

  @BR2 @BR13 @BRK-1200
  Scenario: An amount above the deposit that the card declines becomes debt
    Given an end user whose card accepts payments
    And a trip on a STANDARD boat has started
    And the end user's card now declines payments
    When the trip ends with 30.01 € due
    Then 30.00 € of the deposit is captured and 0.00 € is released
    And the charge of 0.01 € is declined
    And the end user's debt is 0.01 €
    And the end user may no longer reserve or unlock a boat

  @BR13 @BRK-1201
  Scenario: A declined deposit holds nothing
    Given an end user whose card declines payments
    When a trip on a STANDARD boat starts
    Then the deposit is declined
    And nothing is held on the card
