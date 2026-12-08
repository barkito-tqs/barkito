@BRK-61
Feature: Report a problem with the boat
  As an end user, I want to report a problem with the boat when I end my trip,
  so that the next user does not get a broken boat.

  The report has a category (engine, hull, battery or other) and an optional note. It sends the
  boat to repair, ahead of the charger and the battery, and the Field Technician reads it on the
  boat's REPAIR ticket.

  Background:
    Given the dock "Old Market" has 2 berths in service and 0 out of service
    And the end user is on a trip on the STANDARD boat "T-01" since 10:00

  @BR20 @BRK-1691
  Scenario: A reported problem sends a charged and plugged-in boat to repair, with the note on its ticket
    Given the boat "T-01" reports being at the dock "Old Market" with 80 % battery, plugged in
    When the end user ends the trip in berth 1 of the dock "Old Market" at 10:12:20 reporting an ENGINE problem: "Noisy when it speeds up"
    Then the boat "T-01" is left REPAIR_REQUIRED
    And the REPAIR ticket of the boat "T-01" shows an ENGINE problem: "Noisy when it speeds up"

  @BRK-1692
  Scenario: A problem can be reported without a note
    Given the boat "T-01" reports being at the dock "Old Market" with 50 % battery, not plugged in
    When the end user ends the trip in berth 1 of the dock "Old Market" at 10:12:20 reporting a HULL problem
    Then the boat "T-01" is left REPAIR_REQUIRED
    And the REPAIR ticket of the boat "T-01" shows a HULL problem with no note

  @BR11 @BRK-1693
  Scenario: Reporting a problem does not change the price of the trip
    Given the boat "T-01" reports being at the dock "Old Market" with 80 % battery, plugged in
    When the end user ends the trip in berth 1 of the dock "Old Market" at 10:12:20 reporting a BATTERY problem
    Then the trip ends with a price of 7.50 €
    And the deposit pays 7.50 € and 22.50 € of it is released
