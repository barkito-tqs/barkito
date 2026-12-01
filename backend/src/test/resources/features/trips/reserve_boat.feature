@BRK-50
Feature: Reserve a boat
  As an end user, I want to reserve a boat for up to 15 minutes,
  so that it is still there when I reach the dock.

  Background:
    Given the dock "Old Market" exists
    And the boat "R-01" of type "STANDARD" is AVAILABLE at the dock "Old Market" with 80 % battery
    And the boat "R-02" of type "XL" is AVAILABLE at the dock "Old Market" with 80 % battery
    And it is 10:00
    And the user has a saved payment method

  @BR8 @BRK-1202
  Scenario: A reserved boat is held for 15 minutes
    When the user reserves the boat "R-01"
    Then the reservation is accepted
    And the reservation expires at 10:15
    And the boat "R-01" is RESERVED

  @BR1 @BRK-1203
  Scenario Outline: The user must meet the minimum age of the boat type
    Given the user is <age> years old
    When the user reserves the boat "<boat>"
    Then the reservation is <outcome>

    Examples:
      | boat | age | outcome                 |
      | R-01 | 17  | refused with status 422 |
      | R-01 | 18  | accepted                |
      | R-02 | 20  | refused with status 422 |
      | R-02 | 21  | accepted                |

  @BR2 @BRK-1204
  Scenario Outline: The user needs a valid payment method and no debt
    Given the user has a debt of <debt> €
    When the user reserves the boat "R-01"
    Then the reservation is <outcome>

    Examples:
      | debt | outcome                 |
      | 0.00 | accepted                |
      | 0.01 | refused with status 422 |

  @BR2 @BRK-1205
  Scenario: The user without a payment method cannot reserve
    Given the user has no payment method
    When the user reserves the boat "R-01"
    Then the reservation is refused with status 422

  @BR3 @BRK-1206
  Scenario: An account holds only one active boat
    Given the user has reserved the boat "R-01"
    When the user reserves the boat "R-02"
    Then the reservation is refused with status 409
    And the boat "R-02" is AVAILABLE

  @BR9 @BRK-1207
  Scenario: One expired reservation does not block new reservations
    Given a reservation of the user expired today at 09:00
    When the user reserves the boat "R-01"
    Then the reservation is accepted

  @BR9 @BRK-1208
  Scenario: Two expired reservations within 24 hours block reservations until 00:00
    Given a reservation of the user expired yesterday at 18:00
    And a reservation of the user expired today at 09:00
    When the user reserves the boat "R-01"
    Then the reservation is refused with status 422

  @BR9 @BRK-1209
  Scenario: The block ends at 00:00
    Given a reservation of the user expired yesterday at 09:00
    And a reservation of the user expired yesterday at 09:30
    When the user reserves the boat "R-01"
    Then the reservation is accepted

  @BR5 @BRK-1210
  Scenario Outline: Only an available boat with at least 30 % battery can be reserved
    Given the boat "R-03" of type "STANDARD" is <state> at the dock "Old Market" with <battery> % battery
    When the user reserves the boat "R-03"
    Then the reservation is <outcome>

    Examples:
      | state     | battery | outcome                 |
      | AVAILABLE | 30      | accepted                |
      | AVAILABLE | 29      | refused with status 409 |
      | CHARGING  | 80      | refused with status 409 |
      | RESERVED  | 80      | refused with status 409 |

  @BR6 @BRK-1211
  Scenario Outline: Reservations are accepted until 21:45
    Given it is <time>
    When the user reserves the boat "R-01"
    Then the reservation is <outcome>

    Examples:
      | time  | outcome                 |
      | 21:45 | accepted                |
      | 21:46 | refused with status 422 |

  @SLO4 @BRK-1212
  Scenario: When several users reserve the same boat at once, exactly one succeeds
    When 5 users reserve the boat "R-01" at the same time
    Then exactly 1 reservation is accepted
    And the other 4 are refused with status 409
