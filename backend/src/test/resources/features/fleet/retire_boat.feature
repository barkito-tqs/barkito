@BRK-48
Feature: Retire a boat
  As an operator, I want to retire a boat with a reason,
  so that boats that are lost or beyond repair leave the fleet for good.

  A boat is retired from INACTIVE for any reason, from REPAIR_REQUIRED as IRREPARABLE, from
  TOW_REQUIRED as LOST or SUNK, and from RETURN_REQUIRED as LOST or STOLEN. "I" am the Field
  Technician of the dev technician token.

  @BRK-1441
  Scenario: A boat beyond repair leaves the fleet for good
    Given the boat "B-85" is in the state "REPAIR_REQUIRED"
    When the operator retires the boat "B-85" as IRREPARABLE
    Then the boat "B-85" is now in the state "RETIRED"

  @BRK-1442
  Scenario: A boat in service is not retired
    Given the boat "B-86" is in the state "AVAILABLE"
    When the operator retires the boat "B-86" as LOST
    Then the operator's request is refused with the status 409
    And the boat "B-86" is now in the state "AVAILABLE"

  @BRK-1443
  Scenario: The open ticket of a retired boat leaves its technician's list
    Given I have a REPAIR ticket for the boat "B-87" due in 20 hours
    When the operator retires the boat "B-87" as IRREPARABLE
    And I open my tickets
    Then I do not see the ticket of "B-87"
