@BRK-52
Feature: Unlock a boat with its QR code
  As an end user, I want to unlock a boat, reserved or not, by scanning its QR code or typing the
  code printed below it, so that I can start my trip at the boat.

  The QR code holds the same six digits printed below it, so scanning and typing send the same
  code. The unlock command goes to the boat by its boat code, never by its unlock code.

  Background:
    Given the dock "Old Market" exists
    And the boat "R-01" of type "STANDARD" is AVAILABLE at the dock "Old Market" with 80 % battery
    And the boat "R-02" of type "XL" is AVAILABLE at the dock "Old Market" with 80 % battery
    And it is 10:00
    And the user has a saved payment method

  @BRK-1444
  Scenario: An unknown code is refused and no unlock command is sent
    When the user types an unlock code that no boat has
    Then the unlock is refused with status 404
    And no unlock command is sent

  @BR13 @BRK-1445
  Scenario: The user unlocks an available boat and starts a trip
    When the user unlocks the boat "R-01" with 3 passengers
    Then the trip starts with 3 passengers
    And an unlock command is sent to the boat "R-01"
    And the boat "R-01" is IN_USE
    And a deposit of 30.00 € is held for the trip

  @BRK-1446
  Scenario: Another user cannot unlock a boat reserved by someone else
    Given another user has reserved the boat "R-01"
    When the user unlocks the boat "R-01" with 1 passenger
    Then the unlock is refused with status 409
    And the boat "R-01" is RESERVED
    And no unlock command is sent

  @BR8 @BRK-1447
  Scenario: The user who reserved the boat unlocks it and the hold fee goes to the trip
    Given the user has reserved the boat "R-01"
    And 14:59 have passed
    When the user unlocks the boat "R-01" with 1 passenger
    Then the trip starts with 1 passenger
    And the trip carries the hold fee of 3.75 € of its reservation
    And the boat "R-01" is IN_USE

  @BR8 @BRK-1448
  Scenario: A reservation is not unlocked from 15 minutes on
    Given the user has reserved the boat "R-01"
    And 15:00 have passed
    When the user unlocks the boat "R-01" with 1 passenger
    Then the unlock is refused with status 409
    And the reservation is EXPIRED with a hold fee of 3.75 €
    And the boat "R-01" is AVAILABLE

  @BR4 @BRK-1449
  Scenario Outline: The passengers cannot exceed the capacity of the boat
    When the user unlocks the boat "<boat>" with <passengers> passengers
    Then the unlock is <outcome>

    Examples:
      | boat | passengers | outcome                 |
      | R-01 | 5          | accepted                |
      | R-01 | 6          | refused with status 422 |
      | R-02 | 10         | accepted                |
      | R-02 | 11         | refused with status 422 |

  @BR6 @BRK-1450
  Scenario Outline: Boats are unlocked only within operating hours
    Given it is <time>
    When the user unlocks the boat "R-01" with 1 passenger
    Then the unlock is <outcome>

    Examples:
      | time  | outcome                 |
      | 07:59 | refused with status 422 |
      | 08:00 | accepted                |
      | 21:59 | accepted                |
      | 22:00 | refused with status 422 |

  @BR1 @BRK-1451
  Scenario Outline: Without a reservation the user must meet the minimum age of the boat type
    Given the user is <age> years old
    When the user unlocks the boat "<boat>" with 1 passenger
    Then the unlock is <outcome>

    Examples:
      | boat | age | outcome                 |
      | R-01 | 17  | refused with status 422 |
      | R-01 | 18  | accepted                |
      | R-02 | 20  | refused with status 422 |
      | R-02 | 21  | accepted                |

  @BR2 @BRK-1452
  Scenario Outline: The user needs a valid payment method and no debt
    Given the user has a debt of <debt> €
    When the user unlocks the boat "R-01" with 1 passenger
    Then the unlock is <outcome>

    Examples:
      | debt | outcome                 |
      | 0.00 | accepted                |
      | 0.01 | refused with status 422 |

  @BR2 @BRK-1453
  Scenario: The user without a payment method cannot unlock
    Given the user has no payment method
    When the user unlocks the boat "R-01" with 1 passenger
    Then the unlock is refused with status 422
    And no unlock command is sent

  @BR3 @BRK-1454
  Scenario: A user with a reservation cannot unlock another boat
    Given the user has reserved the boat "R-02"
    When the user unlocks the boat "R-01" with 1 passenger
    Then the unlock is refused with status 409
    And the boat "R-01" is AVAILABLE

  @BR3 @BRK-1455
  Scenario: A user on a trip cannot unlock another boat
    Given the user has unlocked the boat "R-02"
    When the user unlocks the boat "R-01" with 1 passenger
    Then the unlock is refused with status 409
    And the boat "R-01" is AVAILABLE

  @BR5 @BRK-1456
  Scenario Outline: An available boat needs at least 30 % battery
    Given the boat "R-03" of type "STANDARD" is AVAILABLE at the dock "Old Market" with <battery> % battery
    When the user unlocks the boat "R-03" with 1 passenger
    Then the unlock is <outcome>

    Examples:
      | battery | outcome                 |
      | 29      | refused with status 409 |
      | 30      | accepted                |

  @BR9 @BRK-1457
  Scenario: Two expired reservations do not stop the user from unlocking without one
    Given a reservation of the user expired yesterday at 18:00
    And a reservation of the user expired today at 09:00
    When the user unlocks the boat "R-01" with 1 passenger
    Then the unlock is accepted

  @BR13 @BRK-1458
  Scenario: A boat that does not answer starts no trip and keeps no deposit
    Given the boat "R-01" does not answer the unlock command
    When the user unlocks the boat "R-01" with 1 passenger
    Then the unlock is refused with status 504
    And the user has no trip in progress
    And no deposit is held for the user
    And the boat "R-01" is AVAILABLE
