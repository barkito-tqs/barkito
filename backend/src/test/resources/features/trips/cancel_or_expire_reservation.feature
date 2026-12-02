@BRK-51
Feature: Cancel or expire a reservation
  As an end user, I want to cancel a reservation I no longer need,
  so that I pay only for the minutes the boat was held.

  Background:
    Given the dock "Old Market" exists
    And the boat "C-01" of type "STANDARD" is AVAILABLE at the dock "Old Market" with 80 % battery
    And the boat "C-02" of type "XL" is AVAILABLE at the dock "Old Market" with 80 % battery
    And it is 10:00
    And the user has a saved payment method

  @BR8 @BRK-1213
  Scenario Outline: Cancelling pays the started minutes of hold
    Given the user has reserved the boat "<boat>"
    When the user cancels the reservation after <held>
    Then the reservation is CANCELLED with a hold fee of <fee> €
    And the boat "<boat>" is AVAILABLE

    Examples:
      | boat | held  | fee  |
      | C-01 | 0:01  | 0.25 |
      | C-01 | 4:20  | 1.25 |
      | C-01 | 14:59 | 3.75 |
      | C-02 | 4:20  | 2.50 |

  @BR8 @BRK-1214
  Scenario: A reservation is still held at 14:59
    Given the user has reserved the boat "C-01"
    When 14:59 have passed
    Then the user still has an active reservation
    And the boat "C-01" is RESERVED

  @BR8 @BRK-1215
  Scenario Outline: A reservation not unlocked by 15:00 expires and pays the maximum
    Given the user has reserved the boat "<boat>"
    When 15:00 have passed
    Then the reservation is EXPIRED with a hold fee of <fee> €
    And the boat "<boat>" is AVAILABLE

    Examples:
      | boat | fee  |
      | C-01 | 3.75 |
      | C-02 | 7.50 |

  @BR9 @BRK-1216
  Scenario: One expired reservation does not block new reservations
    Given the user has reserved the boat "C-01"
    And 15:00 have passed
    When the user reserves the boat "C-01"
    Then the reservation is accepted

  @BR9 @BRK-1217
  Scenario: Two expired reservations within 24 hours block new reservations until 00:00
    Given the user has reserved the boat "C-01"
    And 15:00 have passed
    And the user has reserved the boat "C-01"
    And 15:00 have passed
    When the user reserves the boat "C-02"
    Then the reservation is refused with status 422

  @BR10 @BRK-1218
  Scenario: A fault on the reserved boat cancels the reservation with no fee
    Given the boat "F-10" of type "XL" is AVAILABLE at the dock "Old Market" with 80 % battery
    And the user has reserved the boat "F-10"
    And 7:00 have passed
    When the boat "F-10" reports a fault
    Then the reservation is CANCELLED with a hold fee of 0.00 €
    And the boat "F-10" is REPAIR_REQUIRED
